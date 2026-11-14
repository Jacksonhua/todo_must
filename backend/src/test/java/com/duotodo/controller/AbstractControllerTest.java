package com.duotodo.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
import com.duotodo.service.RateLimiter;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Controller 测试的公共基类。
 *
 * <p>{@code @WebMvcTest} 的切片白名单里包含 {@code HandlerInterceptor}，
 * 所以限流拦截器会被加载，而它依赖的 {@code RateLimiter}（{@code @Service}）和
 * {@code AppProperties}（靠 {@code @ConfigurationPropertiesScan} 注册，切片里不生效）
 * 都被排除了。这里统一 mock 掉。
 *
 * <p>{@code tryAcquire} 必须**默认放行** —— Mockito 对 boolean 的默认值是 false，
 * 否则所有写接口的测试都会变成 429。
 *
 * <p>每个用例结束后**清空 SecurityContext** —— 否则上一个用例留下的认证态会被
 * JWT 过滤器当成"已经登录"直接跳过解析，后续用例跟着一起挂。
 */
abstract class AbstractControllerTest {

    @MockBean
    protected RateLimiter rateLimiter;

    @MockBean
    protected AppProperties appProperties;

    @BeforeEach
    void allowRateLimit() {
        when(rateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).thenReturn(true);
        when(appProperties.getRateLimit()).thenReturn(new AppProperties.RateLimit());
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }
}
