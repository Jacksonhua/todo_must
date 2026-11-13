package com.duotodo.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.InvitationCodeView;
import com.duotodo.dto.InvitationView;
import com.duotodo.security.JwtService;
import com.duotodo.service.InvitationService;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(InvitationController.class)
@Import(SecurityConfig.class)
class InvitationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private InvitationService invitationService;

    @MockBean
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        when(jwtService.parseUserId("good-token")).thenReturn(7L);
    }

    @Test
    @DisplayName("生成邀请码需要令牌")
    void createRequiresToken() throws Exception {
        mockMvc.perform(post("/api/v1/relations/invitations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"背单词\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("生成邀请码：返回邀请码与目标")
    void createReturnsCode() throws Exception {
        LocalDateTime expiresAt = LocalDateTime.of(2026, 11, 21, 10, 0);
        when(invitationService.create(eq(7L), eq("背单词")))
                .thenReturn(new InvitationCodeView("abc123", expiresAt, "背单词"));

        mockMvc.perform(post("/api/v1/relations/invitations")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"背单词\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("abc123"))
                .andExpect(jsonPath("$.data.goalTitle").value("背单词"));
    }

    @Test
    @DisplayName("目标为空 → 40001")
    void createValidatesBlankTitle() throws Exception {
        mockMvc.perform(post("/api/v1/relations/invitations")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("目标超过 20 字 → 40002")
    void createRejectsTooLongTitle() throws Exception {
        mockMvc.perform(post("/api/v1/relations/invitations")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"一二三四五六七八九十一二三四五六七八九十一二三\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002));
    }

    @Test
    @DisplayName("查邀请码：返回邀请人昵称与目标")
    void findReturnsInvitation() throws Exception {
        when(invitationService.find("abc123"))
                .thenReturn(new InvitationView("小明", "http://avatar", "背单词",
                        LocalDateTime.of(2026, 11, 21, 10, 0)));

        mockMvc.perform(get("/api/v1/invitations/abc123").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("小明"))
                .andExpect(jsonPath("$.data.goalTitle").value("背单词"));
    }

    @Test
    @DisplayName("查邀请码：不存在 → 40404")
    void findMissingInvitation() throws Exception {
        when(invitationService.find("nope"))
                .thenThrow(new BusinessException(ErrorCode.INVITATION_NOT_FOUND));

        mockMvc.perform(get("/api/v1/invitations/nope").header("Authorization", "Bearer good-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40404));
    }
}
