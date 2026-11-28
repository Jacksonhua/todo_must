-- 关系改「代次」：同一对 (被监督者, 监督者) 可以有几段关系，断卡后重新接受就是新的一段。
--
-- 原来的主键是 (supervised_id, supervisor_id)，装不下第二段。换成自增 id，
-- 唯一键落到 (supervised_id, supervisor_id, generation) 上。
--
-- 先拆掉 goal 对旧主键的复合外键，否则改主键会失败。
ALTER TABLE `goal` DROP FOREIGN KEY `fk_goal_rel`;

-- 注意：主键、新唯一键必须放在**同一句** ALTER 里。
-- fk_rel_supervised 要求 supervised_id 上有索引，而它原来只被主键的最左列覆盖 ——
-- 先把主键删掉、下一句再加唯一键，中间那一刻外键就悬空了，MySQL 会报 1553。
ALTER TABLE `relation`
    DROP PRIMARY KEY,
    ADD COLUMN `id` BIGINT NOT NULL AUTO_INCREMENT FIRST,
    ADD COLUMN `generation` INT NOT NULL DEFAULT 1 COMMENT '第几段关系，从 1 开始' AFTER `supervisor_id`,
    ADD COLUMN `streak_count` INT NOT NULL DEFAULT 0 COMMENT '连胜天数' AFTER `remaining_count`,
    ADD COLUMN `consecutive_postpones` INT NOT NULL DEFAULT 0 COMMENT '连续推迟次数' AFTER `streak_count`,
    ADD COLUMN `immunity_expires_at` DATETIME NULL COMMENT '豁免到期时间，NULL=没有豁免' AFTER `consecutive_postpones`,
    ADD COLUMN `last_settled_on` DATE NULL COMMENT '最后结算到哪一天，结算幂等用' AFTER `immunity_expires_at`,
    ADD PRIMARY KEY (`id`),
    ADD UNIQUE KEY `uk_relation_generation` (`supervised_id`, `supervisor_id`, `generation`),
    ADD KEY `idx_relation_active` (`supervised_id`, `supervisor_id`, `status`);
