-- 目标下的留言流。
--
-- 和 comment 表的区别（别混）：
--   comment  = 挂在【事件】上，只有监督者能写，写的时候顺带"确认授权"，会让额度 +1
--   goal_note = 挂在【目标】上，双方都能写，**不加额度、不改 confirmed_at、不推送**
--
-- 一条目标一条流，不分项（哪怕说的是某一项，也是写在总流里）。

CREATE TABLE `goal_note` (
  `id`         BIGINT AUTO_INCREMENT PRIMARY KEY,
  `goal_id`    BIGINT       NOT NULL COMMENT '所属目标',
  `author_id`  BIGINT       NOT NULL COMMENT '作者；本人或监督者',
  `content`    VARCHAR(255) NOT NULL COMMENT '留言内容',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `read_at`    DATETIME     NULL COMMENT '对方读过的时刻；为空 = 未读（一条留言只有一个收件人）',
  KEY `idx_note_goal` (`goal_id`, `created_at`),
  KEY `idx_note_unread` (`goal_id`, `read_at`),
  CONSTRAINT `fk_note_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='目标下的双向留言流';
