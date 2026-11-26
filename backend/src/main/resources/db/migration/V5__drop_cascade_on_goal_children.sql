-- 去掉 goal_item / goal_note 上的 ON DELETE CASCADE，与 V1 里其余 10 个外键保持一致。
--
-- 为什么不要 CASCADE：
--   这个库里打卡记录、清单、留言都是**可回看的历史**（"历史只增不改"）。
--   真到了要删 goal 的那天，需要的是"报错拦住我"，而不是"静默把这一天的
--   清单和留言一起抹掉"。
--
-- 为什么还保留外键：
--   不带级联的外键仍然挡两类错 ——
--     1) 插入孤儿数据（清单项挂到不存在的 goal 上）→ ERROR 1452
--     2) 误删父行留下垃圾（删 goal 但子行还在）  → ERROR 1451
--
-- 为什么不直接改 V3/V4：
--   已发布的迁移文件禁止修改（AGENTS.md §6）。Flyway 会把改过的文件当成
--   "校验和不一致"，已经在跑的环境会直接启动失败。只能新加一版来纠正。

ALTER TABLE `goal_item` DROP FOREIGN KEY `fk_item_goal`;
ALTER TABLE `goal_item`
  ADD CONSTRAINT `fk_item_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`);

ALTER TABLE `goal_note` DROP FOREIGN KEY `fk_note_goal`;
ALTER TABLE `goal_note`
  ADD CONSTRAINT `fk_note_goal` FOREIGN KEY (`goal_id`) REFERENCES `goal` (`id`);
