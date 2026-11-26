package com.duotodo.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.LoginResponse;
import com.duotodo.dto.UserView;
import com.duotodo.security.JwtService;
import com.duotodo.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuthService authService;

    @MockBean
    private JwtService jwtService;

    @Test
    @DisplayName("登录不需要令牌")
    void loginNeedsNoToken() throws Exception {
        when(authService.login(any())).thenReturn(new LoginResponse("issued-token", 7L, "小明", ""));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"code-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.token").value("issued-token"))
                .andExpect(jsonPath("$.data.userId").value(7));
    }

    @Test
    @DisplayName("登录参数缺失 → 40001")
    void loginValidatesInput() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("没带令牌访问受保护接口 → 401 + 40101")
    void protectedEndpointRequiresToken() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("带有效令牌访问受保护接口 → 200")
    void protectedEndpointAcceptsValidToken() throws Exception {
        when(jwtService.parseUserId("good-token")).thenReturn(7L);
        when(authService.currentUser(7L)).thenReturn(new UserView(7L, "小明", ""));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(7))
                .andExpect(jsonPath("$.data.nickname").value("小明"));
    }

    @Test
    @DisplayName("令牌指向的用户已不存在 → 401 + 40101，客户端会重新登录")
    void deletedUserMeansTokenInvalid() throws Exception {
        when(jwtService.parseUserId("ghost-token")).thenReturn(36L);
        when(authService.currentUser(36L))
                .thenThrow(new com.duotodo.common.BusinessException(com.duotodo.common.ErrorCode.TOKEN_INVALID));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer ghost-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("令牌无效 → 401 + 40101")
    void invalidTokenIsRejected() throws Exception {
        when(jwtService.parseUserId("bad-token"))
                .thenThrow(new com.duotodo.common.BusinessException(com.duotodo.common.ErrorCode.TOKEN_INVALID));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer bad-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }
}
