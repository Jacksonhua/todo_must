-- 目标下的子任务清单。
--
-- 为什么挂在 goal 上而不是 relation 上：
--   goal 本身就是「某一天」的载体（due_date），未来做日历时按 due_date 聚合即可。
--   挂到 relation 上就变成"一份长期清单"，日历就还原不出"那天清单长什么样"。
--
-- 历史只增不改：打卡后当天的清单随 goal 冻结（COMPLETED），改期是"终止 + 新建"，
-- 旧那天的清单原样保留。

CREATE TABLE `goal_item` (
  `id`           BIGINT AUTO_INCREMENT PRIMARY KEY,
  `goal_id`      BIGINT      NOT NULL COMMENT '所属目标',
  `title`        VARCHAR(20) NOT NULL COMMENT '子任务内容；与 goal.title 同样 ≤20 字',
  `important`    TINYINT     NOT NULL DEFAULT 0 COMMENT '1-重要',
  `urgent`       TINYINT     NOT NULL DEFAULT 0 COMMENT '1-紧急',
  `repeat_daily` TINYINT     NOT NULL DEFAULT 0 COMMENT '1-每天重复：打卡时复制到明天那条',
  `done`         TINYINT     NOT NULL DEFAULT 0 COMMENT '1-已完成；只有到期日 ≤ 今天才能改',
  `sort_order`   INT         NOT NULL DEFAULT 0 COMMENT '展示顺序，按插入顺序，不按重要度重排',
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY `idx_item_goal` (`goal_id`, `sort_order`),
  CONSTRAINT `fk_item_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='目标下的子任务（可选，0~5 项）';

-- 邀请时填的清单，接受邀请时展开成第一条目标的 goal_item。
-- 只做中转，不在接口里返回（接受页不展示清单）。
ALTER TABLE `invitation`
  ADD COLUMN `items_json` TEXT NULL COMMENT '邀请时填的清单（JSON 数组），接受时展开';
