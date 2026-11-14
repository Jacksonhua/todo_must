-- 目标状态补一个「关系解散导致终止」。
-- 之前解散关系时没有单独的状态可标，只能借用「已改期终止」，语义不对。
--
-- 新增码值不需要改列类型，只是把注释补全 —— 列本来就是 TINYINT。
ALTER TABLE `goal`
  MODIFY COLUMN `status` TINYINT NOT NULL DEFAULT 0
  COMMENT '0-进行中 1-已完成 2-已改期终止 3-关系解散终止';
