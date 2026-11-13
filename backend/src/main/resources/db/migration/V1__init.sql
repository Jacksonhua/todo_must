-- =============================================================================
-- 「双人 Todo」微信小程序 —— MySQL 8.0 初始结构
--
-- 设计要点（改这个文件前请先读）：
--
--  1. 关系是【有向】的：relation = (被监督者 supervised_id, 监督者 supervisor_id)
--     联合主键。一条关系 = 一条目标链 = 一份额度。
--     互相监督 = 两条关系（A 拉 B 一条，B 拉 A 一条）。
--     同一个人可以同时被多个人监督 → 在多行里当 supervised_id，联合主键不冲突。
--
--  2. 目标链归【被监督者】。监督者在一条关系里没有自己的目标。
--     通知只从被监督者流向监督者 → 只有监督者需要授权（持有额度）。
--
--  3. 打卡 = 完成当前目标 + 同时提交下一个目标（强制，链条不可断）。
--     下一条目标的 due_date = max(当前目标 due_date + 1, 今天)。
--
--  4. 事件（event）统一承载「完成 / 未完成 / 改期」，同时兼任站内通知：
--     pushed=0 表示没推出去，只留在站内等人来看。
--     文档里的 in_app_notification 表已删除 —— 站内兜底本来就是推送的失败分支。
--
--  5. 额度合并进 relation.remaining_count（与关系 1:1）。
--     扣减语义：在【尝试推送时】扣减，失败不回补 → 服务端计数永远 <= 微信真实计数。
--     （微信没有查询剩余订阅次数的接口，回补 = 赌，赌错会导致通知功能永久失效。）
--
--  6. goal.title 限 VARCHAR(20)：微信订阅消息 thing 字段上限就是 20 字，
--     在 DB 层卡死，从根上消灭 47003（参数错误）。打卡心得 note 不进微信模板。
--
--  7. event.UNIQUE (goal_id, type) 保证幂等：一条目标最多一次完成 / 一次未完成 /
--     一次改期。21:00 定时任务重复执行也不会产生重复事件。
--     （完成与未完成可以同时存在 —— 21:00 判定未完成后当晚补打卡，会产生两条事件，
--      这正是「如实推送」语义所要求的。）
--
--  8. 全局时区固定 Asia/Shanghai：到期日、21:00 判定、小程序端显示日期都按它算。
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- 1. 用户
-- -----------------------------------------------------------------------------
CREATE TABLE `sys_user` (
  `id`         BIGINT AUTO_INCREMENT PRIMARY KEY,
  `openid`     VARCHAR(64)  NOT NULL COMMENT '微信OpenID',
  `nickname`   VARCHAR(32)  NOT NULL DEFAULT '' COMMENT '昵称（推送时截断到20字）',
  `avatar_url` VARCHAR(255) NOT NULL DEFAULT '' COMMENT '头像链接',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_openid` (`openid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户表';

-- -----------------------------------------------------------------------------
-- 2. 邀请码（「组队」的凭证；被接受后生成一条 relation + 一条初始目标）
--
--    流程：被监督者点「邀请 TA 监督我」并写下自己的第一个目标
--          → 生成 code（同时带上目标标题）→ 分享给监督者
--          → 监督者点「接受并开启提醒」（这一次点击同时拉起微信订阅授权弹窗）
--          → POST /invitations/{code}/accept 携带 granted=true/false
--          → 建关系 + 创建初始目标（到期日=今天）+ 额度 +1
-- -----------------------------------------------------------------------------
CREATE TABLE `invitation` (
  `code`          VARCHAR(32) NOT NULL COMMENT '邀请码',
  `supervised_id` BIGINT     NOT NULL COMMENT '被监督者=邀请发起人',
  `goal_title`    VARCHAR(20) NOT NULL COMMENT '被监督者的第一个目标，接受时创建',
  `expires_at`    DATETIME    NOT NULL COMMENT '过期时间',
  `used_by`       BIGINT     NULL COMMENT '接受者=监督者',
  `used_at`       DATETIME   NULL,
  `created_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`code`),
  KEY `idx_supervised` (`supervised_id`),
  KEY `idx_expires` (`expires_at`),
  CONSTRAINT `fk_inv_supervised` FOREIGN KEY (`supervised_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='邀请码表';

-- -----------------------------------------------------------------------------
-- 3. 关系（有向对）= 一条目标链 = 一份额度
-- -----------------------------------------------------------------------------
CREATE TABLE `relation` (
  `supervised_id`   BIGINT NOT NULL COMMENT '被监督者（链的归属人）',
  `supervisor_id`   BIGINT NOT NULL COMMENT '监督者（持额度、收通知）',
  `status`          TINYINT NOT NULL DEFAULT 1 COMMENT '1-正常 2-已解散',
  `remaining_count` INT    NOT NULL DEFAULT 0 COMMENT '监督者剩余的推送次数',
  `created_at`      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`supervised_id`, `supervisor_id`),
  KEY `idx_supervisor` (`supervisor_id`),
  CONSTRAINT `fk_rel_supervised` FOREIGN KEY (`supervised_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_rel_supervisor` FOREIGN KEY (`supervisor_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='关系表';

-- -----------------------------------------------------------------------------
-- 4. 目标链上的一个目标
--    一个关系下同一时刻只有一条 status=0 的目标（链不可分叉）。
-- -----------------------------------------------------------------------------
CREATE TABLE `goal` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `supervised_id` BIGINT NOT NULL COMMENT '被监督者（目标的归属人）',
  `supervisor_id` BIGINT NOT NULL COMMENT '所属关系',
  `title`         VARCHAR(20) NOT NULL COMMENT '目标内容：微信thing上限20字，DB层卡死',
  `due_date`      DATE    NOT NULL COMMENT '到期日；21:00未完成即产生「未完成」事件',
  `status`        TINYINT NOT NULL DEFAULT 0 COMMENT '0-进行中 1-已完成 2-已改期终止',
  `created_at`    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `completed_at`  DATETIME NULL,
  KEY `idx_due` (`status`, `due_date`) COMMENT '21:00定时任务扫描用',
  KEY `idx_chain` (`supervised_id`, `supervisor_id`, `status`, `due_date`),
  CONSTRAINT `fk_goal_rel` FOREIGN KEY (`supervised_id`, `supervisor_id`)
    REFERENCES `relation` (`supervised_id`, `supervisor_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='目标表';

-- -----------------------------------------------------------------------------
-- 5. 打卡记录
--    一条目标只能打卡一次（补打也只能一次）→ uk_goal。
-- -----------------------------------------------------------------------------
CREATE TABLE `completion` (
  `id`           BIGINT AUTO_INCREMENT PRIMARY KEY,
  `goal_id`      BIGINT     NOT NULL,
  `note`         VARCHAR(255) NOT NULL DEFAULT '' COMMENT '打卡心得：只进小程序，不进微信模板',
  `completed_at` DATETIME   NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_goal` (`goal_id`),
  KEY `idx_time` (`completed_at`),
  CONSTRAINT `fk_comp_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='打卡记录表';

-- -----------------------------------------------------------------------------
-- 6. 事件（完成 / 未完成 / 改期）—— 同时兼任站内通知
--    pushed=0 → 没推出去，只留在站内
--    read_at IS NULL → 未读（首页红点）
--    confirmed_at → 监督者确认（=授权，额度+1），幂等：同一事件只能确认一次
-- -----------------------------------------------------------------------------
CREATE TABLE `event` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `supervised_id` BIGINT NOT NULL COMMENT '事件主体：被监督者',
  `supervisor_id` BIGINT NOT NULL COMMENT '事件接收者：监督者',
  `type`          TINYINT NOT NULL COMMENT '1-完成 2-未完成 3-改期',
  `goal_id`       BIGINT NOT NULL COMMENT '关联目标',
  `completion_id` BIGINT NULL COMMENT '关联打卡记录（type=1时有）',
  `pushed`        TINYINT NOT NULL DEFAULT 0 COMMENT '1=已推送微信',
  `read_at`       DATETIME NULL COMMENT 'NULL=未读（红点）',
  `confirmed_at`  DATETIME NULL COMMENT '监督者确认时刻，幂等',
  `created_at`    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_goal_type` (`goal_id`, `type`) COMMENT '幂等：定时任务重复执行不会重复生成',
  KEY `idx_inbox` (`supervisor_id`, `read_at`, `created_at`) COMMENT '收件箱/红点',
  KEY `idx_relation` (`supervised_id`, `supervisor_id`, `created_at`) COMMENT '关系内历史',
  CONSTRAINT `fk_event_supervised` FOREIGN KEY (`supervised_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_event_supervisor` FOREIGN KEY (`supervisor_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_event_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`),
  CONSTRAINT `fk_event_completion` FOREIGN KEY (`completion_id`) REFERENCES `completion` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='事件表';

-- -----------------------------------------------------------------------------
-- 7. 评论（流水，不覆盖）
--    确认不在这里 —— 确认是幂等的授权动作，放在 event.confirmed_at。
-- -----------------------------------------------------------------------------
CREATE TABLE `comment` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `event_id`      BIGINT NOT NULL,
  `supervisor_id` BIGINT NOT NULL COMMENT '评论者=监督者',
  `content`       VARCHAR(255) NOT NULL DEFAULT '' COMMENT '评论内容',
  `created_at`    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_event` (`event_id`, `created_at`),
  CONSTRAINT `fk_comment_event` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`),
  CONSTRAINT `fk_comment_user` FOREIGN KEY (`supervisor_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='评论表';
