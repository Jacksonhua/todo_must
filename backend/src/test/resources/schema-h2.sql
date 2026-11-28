-- =============================================================================
-- H2 测试库结构（MODE=MySQL）
--
-- 为什么不直接跑 Flyway 迁移：
--   V1 里有 MySQL 专有的**索引注释**（KEY `idx_due` (...) COMMENT '...'），
--   H2 会报 "Syntax error ... expected USING, ,, )"。
--   已发布的迁移文件又不能改（AGENTS.md §6），所以这里维护一份**可执行的最终结构**。
--
-- 维护约定：
--   新增迁移如果改了表/列，**这里要同步**。同步漏了不会静默通过 ——
--   MapperSqlTest 会在"列不存在 / 类型不匹配"时直接报红。
--   这里只求"能把 SQL 跑对"，不追求和 MySQL 完全一致的 DDL 细节
--   （字符集、索引注释、ON UPDATE 这些对查询语义没影响）。
-- =============================================================================

DROP TABLE IF EXISTS `push_log`;
DROP TABLE IF EXISTS `goal_note`;
DROP TABLE IF EXISTS `goal_item`;
DROP TABLE IF EXISTS `comment`;
DROP TABLE IF EXISTS `event`;
DROP TABLE IF EXISTS `completion`;
DROP TABLE IF EXISTS `goal`;
DROP TABLE IF EXISTS `invitation`;
DROP TABLE IF EXISTS `relation`;
DROP TABLE IF EXISTS `sys_user`;

CREATE TABLE `sys_user` (
  `id`         BIGINT AUTO_INCREMENT PRIMARY KEY,
  `openid`     VARCHAR(64)  NOT NULL,
  `nickname`   VARCHAR(32)  NOT NULL DEFAULT '',
  `avatar_url` VARCHAR(255) NOT NULL DEFAULT '',
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_openid` (`openid`)
);

CREATE TABLE `invitation` (
  `code`          VARCHAR(32) NOT NULL PRIMARY KEY,
  `supervised_id` BIGINT      NOT NULL,
  `goal_title`    VARCHAR(20) NOT NULL,
  `expires_at`    DATETIME    NOT NULL,
  `used_by`       BIGINT      NULL,
  `used_at`       DATETIME    NULL,
  `created_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `items_json`    TEXT        NULL,
  CONSTRAINT `fk_inv_supervised` FOREIGN KEY (`supervised_id`) REFERENCES `sys_user` (`id`)
);

CREATE TABLE `relation` (
  `id`                   BIGINT AUTO_INCREMENT PRIMARY KEY,
  `supervised_id`        BIGINT  NOT NULL,
  `supervisor_id`        BIGINT  NOT NULL,
  `generation`           INT     NOT NULL DEFAULT 1,
  `status`               TINYINT NOT NULL DEFAULT 1,
  `remaining_count`      INT     NOT NULL DEFAULT 0,
  `streak_count`         INT     NOT NULL DEFAULT 0,
  `consecutive_postpones` INT    NOT NULL DEFAULT 0,
  `immunity_expires_at`  DATETIME NULL,
  `last_settled_on`      DATE     NULL,
  `created_at`           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at`           DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_relation_generation` (`supervised_id`, `supervisor_id`, `generation`),
  KEY `idx_relation_active` (`supervised_id`, `supervisor_id`, `status`),
  CONSTRAINT `fk_rel_supervised` FOREIGN KEY (`supervised_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_rel_supervisor` FOREIGN KEY (`supervisor_id`) REFERENCES `sys_user` (`id`)
);

CREATE TABLE `goal` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `relation_id`   BIGINT      NOT NULL,
  `supervised_id` BIGINT      NOT NULL,
  `supervisor_id` BIGINT      NOT NULL,
  `title`         VARCHAR(20) NOT NULL,
  `due_date`      DATE        NOT NULL,
  `status`        TINYINT     NOT NULL DEFAULT 0,
  `created_at`    DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `completed_at`  DATETIME    NULL,
  CONSTRAINT `fk_goal_relation` FOREIGN KEY (`relation_id`) REFERENCES `relation` (`id`)
);

CREATE TABLE `completion` (
  `id`           BIGINT AUTO_INCREMENT PRIMARY KEY,
  `goal_id`      BIGINT       NOT NULL,
  `note`         VARCHAR(255) NOT NULL DEFAULT '',
  `completed_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_goal` (`goal_id`),
  CONSTRAINT `fk_comp_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`)
);

CREATE TABLE `event` (
  `id`                BIGINT  AUTO_INCREMENT PRIMARY KEY,
  `relation_id`       BIGINT  NOT NULL,
  `supervised_id`     BIGINT  NOT NULL,
  `supervisor_id`     BIGINT  NOT NULL,
  `receiver_id`       BIGINT  NOT NULL,
  `type`              TINYINT NOT NULL,
  `goal_id`           BIGINT  NOT NULL,
  `completion_id`     BIGINT  NULL,
  `pushed`            TINYINT NOT NULL DEFAULT 0,
  `read_at`           DATETIME NULL,
  `counterpart_read_at` DATETIME NULL,
  `confirmed_at`      DATETIME NULL,
  `created_at`        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY `uk_goal_type_receiver` (`goal_id`, `type`, `receiver_id`),
  CONSTRAINT `fk_event_supervised` FOREIGN KEY (`supervised_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_event_supervisor` FOREIGN KEY (`supervisor_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_event_receiver` FOREIGN KEY (`receiver_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_event_relation` FOREIGN KEY (`relation_id`) REFERENCES `relation` (`id`),
  CONSTRAINT `fk_event_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`),
  CONSTRAINT `fk_event_completion` FOREIGN KEY (`completion_id`) REFERENCES `completion` (`id`)
);

CREATE TABLE `push_log` (
  `id`          BIGINT AUTO_INCREMENT PRIMARY KEY,
  `event_id`    BIGINT      NOT NULL,
  `template_id` VARCHAR(64) NULL,
  `result`      TINYINT     NOT NULL,
  `error_code`  INT         NULL,
  `created_at`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT `fk_push_event` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`)
);

CREATE TABLE `comment` (
  `id`            BIGINT AUTO_INCREMENT PRIMARY KEY,
  `event_id`      BIGINT       NOT NULL,
  `supervisor_id` BIGINT       NOT NULL,
  `content`       VARCHAR(255) NOT NULL DEFAULT '',
  `created_at`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT `fk_comment_event` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`),
  CONSTRAINT `fk_comment_user` FOREIGN KEY (`supervisor_id`) REFERENCES `sys_user` (`id`)
);

CREATE TABLE `goal_item` (
  `id`           BIGINT AUTO_INCREMENT PRIMARY KEY,
  `goal_id`      BIGINT      NOT NULL,
  `title`        VARCHAR(20) NOT NULL,
  `important`    TINYINT     NOT NULL DEFAULT 0,
  `urgent`       TINYINT     NOT NULL DEFAULT 0,
  `repeat_daily` TINYINT     NOT NULL DEFAULT 0,
  `done`         TINYINT     NOT NULL DEFAULT 0,
  `sort_order`   INT         NOT NULL DEFAULT 0,
  `created_at`   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT `fk_item_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`)
);

CREATE TABLE `goal_note` (
  `id`         BIGINT AUTO_INCREMENT PRIMARY KEY,
  `goal_id`    BIGINT       NOT NULL,
  `author_id`  BIGINT       NOT NULL,
  `content`    VARCHAR(255) NOT NULL,
  `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `read_at`    DATETIME     NULL,
  CONSTRAINT `fk_note_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`)
);

CREATE TABLE `user_push_quota` (
  `user_id`         BIGINT      NOT NULL,
  `template_id`     VARCHAR(32) NOT NULL,
  `remaining_count` INT         NOT NULL DEFAULT 0,
  `updated_at`      DATETIME    NOT NULL,
  PRIMARY KEY (`user_id`, `template_id`),
  CONSTRAINT `fk_quota_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`)
);
