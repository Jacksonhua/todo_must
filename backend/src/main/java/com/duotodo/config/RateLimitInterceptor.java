package com.duotodo.config;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.security.LoginUser;
import com.duotodo.service.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 写接口限流。
 *
 * <p>按 **用户 + 方法 + 路径** 限流。没登录的请求放行 —— 那是鉴权该管的事，
 * 这里不重复拦。
 *
 * <p>注意这不是"自建拦截器做认证" —— 认证一律走 Spring Security 的过滤器链，
 * 这里只做限流。
 */
@Component
@RequiredArgsConstructor
public class RateLimitInterceptor implements HandlerInterceptor {

    private static final Set<String> WRITE_METHODS = Set.of("POST", "PUT", "PATCH", "DELETE");

    private final RateLimiter rateLimiter;
    private final AppProperties appProperties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!WRITE_METHODS.contains(request.getMethod())) {
            return true;
        }
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof LoginUser user)) {
            return true;
        }

        AppProperties.RateLimit config = appProperties.getRateLimit();
        // 只用路径、不带查询串 —— 否则 key 的基数会被参数撑爆
        String key = "write:" + user.userId() + ":" + request.getMethod() + ":" + request.getRequestURI();
        boolean allowed = rateLimiter.tryAcquire(key, config.getWriteLimit(),
                Duration.ofSeconds(config.getWriteWindowSeconds()));
        if (!allowed) {
            throw new BusinessException(ErrorCode.RATE_LIMITED);
        }
        return true;
    }
}
