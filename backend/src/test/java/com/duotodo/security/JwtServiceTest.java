package com.duotodo.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private AppProperties appProperties;
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getJwt().setSecret(SECRET);
        Clock fixed = Clock.fixed(Instant.parse("2026-11-14T00:00:00Z"), ZoneOffset.UTC);
        jwtService = new JwtService(appProperties, fixed);
    }

    @Test
    @DisplayName("签发的令牌能解析回 userId")
    void issueAndParse() {
        String token = jwtService.issue(42L);

        assertThat(jwtService.parseUserId(token)).isEqualTo(42L);
    }

    @Test
    @DisplayName("令牌有效期按配置的天数算")
    void expiryFollowsConfiguredDays() {
        String token = jwtService.issue(42L);

        assertThat(jwtService.parseUserId(token)).isNotNull();
        // 有效期由签发时的 Clock 决定；改配置后再签发应得到不同的令牌
        appProperties.getJwt().setExpireDays(1);
        String shortLived = jwtService.issue(42L);

        assertThat(shortLived).isNotEqualTo(token);
    }

    @Test
    @DisplayName("过期判断用注入的 Clock —— 而不是真实时间")
    void expiryUsesInjectedClock() {
        // 签发时的固定时间是 2026-11-14，默认 7 天有效期
        String token = jwtService.issue(42L);

        Clock later = Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);
        JwtService afterExpiry = new JwtService(appProperties, later);

        assertThatThrownBy(() -> afterExpiry.parseUserId(token))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    @Test
    @DisplayName("被篡改的令牌 → 40101")
    void tamperedToken() {
        String token = jwtService.issue(42L);

        assertThatThrownBy(() -> jwtService.parseUserId(token + "x"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    @Test
    @DisplayName("乱码令牌 → 40101")
    void garbageToken() {
        assertThatThrownBy(() -> jwtService.parseUserId("not-a-token"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    @Test
    @DisplayName("未配置密钥 → 构造即失败，不静默降级")
    void blankSecretFailsFast() {
        appProperties.getJwt().setSecret("");

        assertThatThrownBy(() -> new JwtService(appProperties, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.jwt.secret");
    }

    @Test
    @DisplayName("密钥短于 256 位 → 构造即失败")
    void shortSecretFailsFast() {
        appProperties.getJwt().setSecret("too-short");

        assertThatThrownBy(() -> new JwtService(appProperties, Clock.systemUTC()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("256");
    }
}
