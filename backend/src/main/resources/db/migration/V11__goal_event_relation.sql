-- goal / event 挂到具体代次上：断关系后旧代次的目标和事件仍然归属旧 relation_id，只读保留。
--
-- supervised_id / supervisor_id 保留（查询方便，也是冗余），但「属于哪一段」只有 relation_id 说得清。
ALTER TABLE `goal`
    ADD COLUMN `relation_id` BIGINT NULL AFTER `id`;

UPDATE `goal` g
    JOIN `relation` r
      ON r.`supervised_id` = g.`supervised_id` AND r.`supervisor_id` = g.`supervisor_id`
SET g.`relation_id` = r.`id`
WHERE g.`relation_id` IS NULL;

ALTER TABLE `goal`
    MODIFY COLUMN `relation_id` BIGINT NOT NULL COMMENT '所属关系代次',
    ADD KEY `idx_goal_relation` (`relation_id`),
    ADD CONSTRAINT `fk_goal_relation` FOREIGN KEY (`relation_id`) REFERENCES `relation` (`id`);

ALTER TABLE `event`
    ADD COLUMN `relation_id` BIGINT NULL AFTER `id`;

UPDATE `event` e
    JOIN `relation` r
      ON r.`supervised_id` = e.`supervised_id` AND r.`supervisor_id` = e.`supervisor_id`
SET e.`relation_id` = r.`id`
WHERE e.`relation_id` IS NULL;

ALTER TABLE `event`
    MODIFY COLUMN `relation_id` BIGINT NOT NULL COMMENT '所属关系代次',
    ADD KEY `idx_event_relation` (`relation_id`),
    ADD CONSTRAINT `fk_event_relation` FOREIGN KEY (`relation_id`) REFERENCES `relation` (`id`);
