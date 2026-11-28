-- 纯告知类事件需要一句话说明「为什么」。
--
-- 断卡的最要紧：收件人得知道是谁没履约，否则只看到「已断卡」会一头雾水。
-- 只给这类事件写，普通事件（完成/未完成/改期）留空。
ALTER TABLE `event`
    ADD COLUMN `reason` VARCHAR(64) NULL COMMENT '一句话说明，给纯告知类事件用' AFTER `type`;
