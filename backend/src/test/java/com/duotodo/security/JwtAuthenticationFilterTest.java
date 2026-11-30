package com.duotodo.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.SysUserMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * JWT 过滤器：令牌里的 id 必须对应一个**真实存在**的用户。
 *
 * <p>只验签名是不够的 —— 重置过库之后，旧令牌仍然能通过签名校验，
 * 但那个 id 已经没有行了。放过去的话，任何带外键的写入都会 500
 * （典型：{@code fk_rel_supervisor}），客户端还以为是服务端坏了。
 */
class JwtAuthenticationFilterTest {

    private final JwtService jwtService = mock(JwtService.class);
    private final SysUserMapper sysUserMapper = mock(SysUserMapper.class);
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, sysUserMapper);

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final FilterChain chain = mock(FilterChain.class);

    @AfterEach
    void clearContext() {
        // 过滤器写的是 ThreadLocal，不清会漏到后面的用例
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("令牌有效且用户存在 → 认证写入 SecurityContext")
    void authenticatesExistingUser() throws Exception {
        when(jwtService.parseUserId("token")).thenReturn(7L);
        when(sysUserMapper.selectById(7L)).thenReturn(user(7L));
        request.addHeader("Authorization", "Bearer token");

        filter.doFilter(request, response, chain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(((LoginUser) authentication.getPrincipal()).userId()).isEqualTo(7L);
    }

    @Test
    @DisplayName("令牌有效但用户已不存在 → 不认证，交给下游返回 401")
    void ghostUserIsNotAuthenticated() throws Exception {
        when(jwtService.parseUserId("token")).thenReturn(7L);
        when(sysUserMapper.selectById(7L)).thenReturn(null);
        request.addHeader("Authorization", "Bearer token");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("令牌无效 → 不认证，也不抛异常（白名单接口照常放行）")
    void invalidTokenPassesThrough() throws Exception {
        when(jwtService.parseUserId("bad")).thenThrow(new BusinessException(ErrorCode.TOKEN_INVALID));
        request.addHeader("Authorization", "Bearer bad");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("没带令牌 → 不查库，直接放行")
    void noTokenSkipsLookup() throws Exception {
        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    private SysUser user(Long id) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setNickname("小明");
        return user;
    }
}
