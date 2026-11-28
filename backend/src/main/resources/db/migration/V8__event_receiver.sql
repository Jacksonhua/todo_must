-- 事件加**收件人**：同一条事实可以有两行（监督者一行、被监督者一行）。
--
-- 为什么必须有：原来的收件箱按 supervisor_id 过滤，被监督者永远收不到任何东西 ——
-- 而他才是 21:00 该动手的人。把「谁该看到」写成一行数据的属性，比在每个查询里
-- 判断「这条该不该给被监督者看」可靠。
--
-- supervised_read_at 改名 counterpart_read_at：它记的**不是收件人**的已读，
-- 而是「非收件人看过这条回应了」。收件人的已读仍然是 read_at。
ALTER TABLE `event`
    ADD COLUMN `receiver_id` BIGINT NULL COMMENT '这条事件的收件人' AFTER `supervisor_id`;

UPDATE `event` SET `receiver_id` = `supervisor_id` WHERE `receiver_id` IS NULL;

ALTER TABLE `event`
    MODIFY COLUMN `receiver_id` BIGINT NOT NULL COMMENT '这条事件的收件人',
    CHANGE COLUMN `supervised_read_at` `counterpart_read_at` DATETIME NULL
        COMMENT 'NULL=非收件人还没看这条「回应」',
    DROP INDEX `uk_goal_type`,
    ADD UNIQUE KEY `uk_goal_type_receiver` (`goal_id`, `type`, `receiver_id`)
        COMMENT '同一个目标的同一类型，每个收件人最多一行',
    DROP INDEX `idx_inbox`,
    ADD KEY `idx_inbox` (`receiver_id`, `read_at`, `created_at`) COMMENT '收件箱/角标';

ALTER TABLE `event`
    ADD CONSTRAINT `fk_event_receiver` FOREIGN KEY (`receiver_id`) REFERENCES `sys_user` (`id`);
