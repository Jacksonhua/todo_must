package com.duotodo.security;

import com.duotodo.common.BusinessException;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.SysUserMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 从 {@code Authorization: Bearer <jwt>} 解析出当前用户，写进 {@code SecurityContextHolder}。
 *
 * <p>用 Spring Security 的标准扩展点（{@code OncePerRequestFilter}），
 * **不**自建 {@code HandlerInterceptor}，**不**用 {@code ThreadLocal} 存当前用户。
 */
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final SysUserMapper sysUserMapper;

    public JwtAuthenticationFilter(JwtService jwtService, SysUserMapper sysUserMapper) {
        this.jwtService = jwtService;
        this.sysUserMapper = sysUserMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = resolveToken(request);
        if (token != null && SecurityContextHolder.getContext().getAuthentication() == null) {
            authenticate(token);
        }
        chain.doFilter(request, response);
    }

    /**
     * 令牌无效时不直接拒绝，而是**放行**给下游的授权规则决定 ——
     * 白名单接口（登录、健康检查）不该因为带了张过期令牌就 401。
     */
    private void authenticate(String token) {
        try {
            Long userId = jwtService.parseUserId(token);
            // 令牌只证明「这个 id 曾被我们签发」，不证明这个用户现在还在库里。
            // 重置过数据库、或拿着另一个环境的令牌打过来时，id 会指向一个不存在的用户，
            // 之后任何带外键的写入（relation.supervisor_id、event.receiver_id、…）都会
            // 直接 500。这里当成未登录，让客户端按 401 重新登录。
            if (!userExists(userId)) {
                SecurityContextHolder.clearContext();
                return;
            }
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(new LoginUser(userId), null, List.of());
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (BusinessException ex) {
            SecurityContextHolder.clearContext();
        }
    }

    private boolean userExists(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            // 只记内部 id，不碰 openid —— 它是敏感字段
            log.warn("令牌指向的用户不存在 userId={}", userId);
            return false;
        }
        return true;
    }

    private String resolveToken(HttpServletRequest request) {
        String header = request.getHeader(HEADER);
        if (header != null && header.startsWith(PREFIX)) {
            return header.substring(PREFIX.length()).trim();
        }
        return null;
    }
}
