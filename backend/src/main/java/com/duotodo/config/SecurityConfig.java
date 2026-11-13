package com.duotodo.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security 配置。
 *
 * <p>认证一律走标准机制：过滤器 + {@code SecurityContextHolder}，
 * 不自建 {@code HandlerInterceptor}、不用 {@code ThreadLocal} 存当前用户。
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    /**
     * 放行路径集中在这里，禁止散落在各处。
     *
     * <p>当前为骨架状态（全部放行）；T-002 接入 JWT 过滤器后收紧为白名单。
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll());
        return http.build();
    }

    /**
     * 口令编码器。当前项目用微信 openid 登录、没有口令，
     * 但一旦有口令就必须是 BCrypt —— 不允许 MD5/SHA1/明文。
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
