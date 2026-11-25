package com.duotodo.security;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/**
 * JWT 的签发与解析。
 *
 * <p>用注入的 {@link Clock} 取当前时间，而不是 {@code Instant.now()} ——
 * 这样令牌有效期才能被测试固定住。
 */
@Service
public class JwtService {

    /** HS256 要求密钥至少 256 位。 */
    private static final int MIN_SECRET_BYTES = 32;

    private final AppProperties appProperties;
    private final Clock clock;
    private final SecretKey secretKey;

    /**
     * 密钥缺失或过短时**构造即失败** —— 应用起不来，好过带着弱密钥对外服务。
     */
    public JwtService(AppProperties appProperties, Clock clock) {
        this.appProperties = appProperties;
        this.clock = clock;
        this.secretKey = buildSecretKey(appProperties.getJwt().getSecret());
    }

    /**
     * 为指定用户签发令牌。
     */
    public String issue(Long userId) {
        Instant now = clock.instant();
        Instant expiry = now.plus(appProperties.getJwt().getExpireDays(), ChronoUnit.DAYS);
        return Jwts.builder()
                .subject(String.valueOf(userId))
                .issuer(appProperties.getJwt().getIssuer())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(secretKey)
                .compact();
    }

    /**
     * 解析令牌并取出 userId。令牌无效或过期一律返回 {@code TOKEN_INVALID}。
     */
    public Long parseUserId(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    // 解析侧也必须用同一个 Clock —— 否则「注入 Clock」只管签发不管校验，
                    // 过期判断仍然看真实时间，测试里固定的时间就不作数了
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Long.valueOf(claims.getSubject());
        } catch (JwtException | IllegalArgumentException ex) {
            // 令牌被篡改、格式错误或已过期 —— 对调用方来说都是同一件事
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }
    }

    private static SecretKey buildSecretKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("未配置 app.jwt.secret，拒绝启动");
        }
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("app.jwt.secret 至少需要 " + MIN_SECRET_BYTES + " 字节（HS256 要求 256 位）");
        }
        return Keys.hmacShaKeyFor(bytes);
    }
}
