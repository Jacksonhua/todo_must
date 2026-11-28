package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.duotodo.common.PushTemplate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 推送额度的自定义 SQL：按用户 + 模板。
 *
 * <p>这里证明的是「SQL 写对了」—— 原子性与并发语义由 {@code -Pintegration} 打真库验。
 */
class UserPushQuotaMapperSqlTest extends AbstractMapperSqlTest {

    @Test
    @DisplayName("没有行时授权 +1：直接插入，不用先查")
    void incrementInsertsWhenAbsent() {
        long userId = user("小A");

        assertThat(userPushQuotaMapper.increment(userId, PushTemplate.DAILY.getKey())).isEqualTo(1);
        assertThat(userPushQuotaMapper.countOrZero(userId, PushTemplate.DAILY)).isEqualTo(1);
    }

    @Test
    @DisplayName("已有行时授权 +1：累加，不插第二行")
    void incrementAccumulates() {
        long userId = user("小A");
        userPushQuotaMapper.increment(userId, PushTemplate.DAILY.getKey());

        userPushQuotaMapper.increment(userId, PushTemplate.DAILY.getKey());

        assertThat(userPushQuotaMapper.countOrZero(userId, PushTemplate.DAILY)).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM `user_push_quota` WHERE `user_id` = ?",
                Integer.class, userId)).isEqualTo(1);
    }

    @Test
    @DisplayName("扣减到 0 以后扣不动（条件更新）")
    void decrementStopsAtZero() {
        long userId = user("小A");
        userPushQuotaMapper.increment(userId, PushTemplate.DAILY.getKey());

        assertThat(userPushQuotaMapper.decrement(userId, PushTemplate.DAILY.getKey())).isEqualTo(1);
        // 已经 0 了：SQL 里的 remaining_count > 0 要挡住
        assertThat(userPushQuotaMapper.decrement(userId, PushTemplate.DAILY.getKey())).isZero();
        assertThat(userPushQuotaMapper.countOrZero(userId, PushTemplate.DAILY)).isZero();
    }

    @Test
    @DisplayName("两个模板互不相通：daily 花光了 break 还在")
    void templatesAreIndependent() {
        long userId = user("小A");
        userPushQuotaMapper.increment(userId, PushTemplate.DAILY.getKey());
        userPushQuotaMapper.increment(userId, PushTemplate.BREAK.getKey());

        userPushQuotaMapper.decrement(userId, PushTemplate.DAILY.getKey());

        assertThat(userPushQuotaMapper.countOrZero(userId, PushTemplate.DAILY)).isZero();
        assertThat(userPushQuotaMapper.countOrZero(userId, PushTemplate.BREAK)).isEqualTo(1);
    }

    @Test
    @DisplayName("没有这一行时额度按 0 算，不是 null")
    void missingRowCountsAsZero() {
        long userId = user("小A");

        assertThat(userPushQuotaMapper.countOrZero(userId, PushTemplate.BREAK)).isZero();
        assertThat(userPushQuotaMapper.decrement(userId, PushTemplate.BREAK.getKey())).isZero();
    }
}
