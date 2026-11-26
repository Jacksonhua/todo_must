-- 被监督者的「对方回应」已读时间。
--
-- 监督者在事件下评论或确认之后，把这一列重置为 NULL —— 对被监督者来说
-- 就变成"有新回应"。和 read_at（监督者的已读时间）分开，两边互不影响。
ALTER TABLE `event`
    ADD COLUMN `supervised_read_at` DATETIME NULL
        COMMENT 'NULL=被监督者还没看过这条回应' AFTER `read_at`;
