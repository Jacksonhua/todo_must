-- 推送额度改成「按用户 + 模板」记。
--
-- 为什么不是按关系：微信的一次性订阅授权是**用户 + 模板**维度，一个人监督三个人，
-- 微信侧也只有一份授权。按关系各记一份，加起来必然超过真实值，于是开始命中 43101 死循环。
--
-- 两个模板分开记（daily / break）：断卡是定时任务，没有点击动作，授权只能在建立关系时拿，
-- 不给它独立额度就会被日常推送吃掉。
CREATE TABLE `user_push_quota` (
    `user_id`         BIGINT      NOT NULL COMMENT '额度属于谁',
    `template_id`     VARCHAR(32) NOT NULL COMMENT 'daily | break',
    `remaining_count` INT         NOT NULL DEFAULT 0 COMMENT '还能推几次',
    `updated_at`      DATETIME    NOT NULL,
    PRIMARY KEY (`user_id`, `template_id`),
    CONSTRAINT `fk_quota_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='按用户 + 模板记的推送额度';

-- 回填：历史额度都是日常推送攒的，没有 break 的来源，所以只汇总到 daily。
-- 一个人可能是多条关系的监督者，按 supervisor_id 求和，不是取其中一条。
INSERT INTO `user_push_quota` (`user_id`, `template_id`, `remaining_count`, `updated_at`)
SELECT `supervisor_id`, 'daily', SUM(`remaining_count`), NOW()
FROM `relation`
GROUP BY `supervisor_id`
HAVING SUM(`remaining_count`) > 0;
