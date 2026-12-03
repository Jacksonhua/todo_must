package com.duotodo.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.SysUserMapper;
import com.duotodo.service.RateLimiter;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Controller 测试的公共基类。
 *
 * <p>{@code @WebMvcTest} 的切片白名单里包含 {@code HandlerInterceptor}，
 * 所以限流拦截器会被加载，而它依赖的 {@code RateLimiter}（{@code @Service}）被排除了，
 * 这里统一 mock 掉。
 *
 * <p>{@code AppProperties} 用 {@code @EnableConfigurationProperties} 注册**真实**的 bean ——
 * 不能用 {@code @MockBean}：那是 mock，{@code getRateLimit()} 会返回 null，
 * 而 {@code RateLimitInterceptor} 在**处理请求时**要读它
 * （打桩写在 {@code @BeforeEach} 里，那时上下文已经建好了，太晚）。
 *
 * <p>{@code tryAcquire} 必须**默认放行** —— Mockito 对 boolean 的默认值是 false，
 * 否则所有写接口的测试都会变成 429。
 *
 * <p>每个用例结束后**清空 SecurityContext** —— 否则上一个用例留下的认证态会被
 * JWT 过滤器当成"已经登录"直接跳过解析，后续用例跟着一起挂。
 */
@EnableConfigurationProperties(AppProperties.class)
abstract class AbstractControllerTest {

    @MockBean
    protected RateLimiter rateLimiter;

    /**
     * JWT 过滤器会拿令牌里的 id 查一次用户 —— 查不到就当未登录（401）。
     *
     * <p>切片测试里没有真实数据源，所以统一给一个「用户存在」的默认桩；
     * 要验幽灵令牌的用例自己覆盖成 {@code null}。
     */
    @MockBean
    protected SysUserMapper sysUserMapper;

    @BeforeEach
    void allowRateLimit() {
        when(rateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).thenReturn(true);
    }

    @BeforeEach
    void existingUser() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setNickname("测试用户");
        when(sysUserMapper.selectById(anyLong())).thenReturn(user);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }
}
