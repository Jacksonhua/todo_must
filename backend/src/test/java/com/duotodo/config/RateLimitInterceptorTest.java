package com.duotodo.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.security.LoginUser;
import com.duotodo.service.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class RateLimitInterceptorTest {

    @Mock
    private RateLimiter rateLimiter;

    private RateLimitInterceptor interceptor;

    @BeforeEach
    void setUp() {
        interceptor = new RateLimitInterceptor(rateLimiter, new AppProperties());
    }

    @AfterEach
    void clearSecurityContext() {
        // 不清会泄漏到后面的测试类：JWT 过滤器看到"已认证"就直接跳过解析
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("写接口超限 → 42901")
    void writeRequestOverLimit() {
        authenticate();
        when(rateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).thenReturn(false);

        assertThatThrownBy(() -> interceptor.preHandle(request("POST", "/api/v1/goals/1/complete"), null, new Object()))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RATE_LIMITED);
    }

    @Test
    @DisplayName("写接口在限额内 → 放行")
    void writeRequestWithinLimit() {
        authenticate();
        when(rateLimiter.tryAcquire(anyString(), anyInt(), any(Duration.class))).thenReturn(true);

        assertThat(interceptor.preHandle(request("POST", "/api/v1/goals/1/complete"), null, new Object())).isTrue();
    }

    @Test
    @DisplayName("读接口不限流")
    void readRequestIsNotLimited() {
        authenticate();

        assertThat(interceptor.preHandle(request("GET", "/api/v1/events"), null, new Object())).isTrue();

        org.mockito.Mockito.verifyNoInteractions(rateLimiter);
    }

    @Test
    @DisplayName("没登录 → 放行（那是鉴权该管的事）")
    void anonymousRequestIsNotLimited() {
        SecurityContextHolder.clearContext();

        assertThat(interceptor.preHandle(request("POST", "/api/v1/goals/1/complete"), null, new Object())).isTrue();

        org.mockito.Mockito.verifyNoInteractions(rateLimiter);
    }

    private void authenticate() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(new LoginUser(7L), null, List.of()));
    }

    private HttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.setRequestURI(uri);
        return request;
    }
}
