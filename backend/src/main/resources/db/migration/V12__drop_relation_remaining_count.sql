-- 额度已经搬到 user_push_quota（按用户 + 模板，V9），旧列留着就是两份真相。
--
-- 这一步是纯清理：没有任何业务再读写它，删掉之后回滚就只能靠备份。
ALTER TABLE `relation` DROP COLUMN `remaining_count`;
