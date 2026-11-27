-- 每次推送尝试一行：成功的、失败的、额度不足没发的、接收方没 openid 的都记。
--
-- 为什么单独一张表：event.pushed 只是个 0/1 快查标记，回答不了
-- 「用的哪个模板、失败错误码是什么、什么时候试的」。
-- 只有 SUCCESS / FAILED 行对应扣了 1 次额度；SKIPPED_* 没扣。
CREATE TABLE `push_log` (
    `id`          BIGINT AUTO_INCREMENT PRIMARY KEY,
    `event_id`    BIGINT      NOT NULL COMMENT '关联事件',
    `template_id` VARCHAR(64) NULL COMMENT '当时用的模板 id；没真正发出去时为 NULL',
    `result`      TINYINT     NOT NULL COMMENT '1-成功 2-失败 3-额度不足跳过 4-接收方没有 openid',
    `error_code`  INT         NULL COMMENT '微信错误码，比如 43101 / 47003',
    `created_at`  DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY `idx_push_event` (`event_id`, `created_at`),
    CONSTRAINT `fk_push_event` FOREIGN KEY (`event_id`) REFERENCES `event` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='微信订阅消息推送尝试';
