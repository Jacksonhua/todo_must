package com.duotodo.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.GoalView;
import com.duotodo.dto.InvitationCodeView;
import com.duotodo.dto.InvitationView;
import com.duotodo.dto.RelationView;
import com.duotodo.entity.GoalStatus;
import com.duotodo.entity.RelationStatus;
import com.duotodo.security.JwtService;
import com.duotodo.service.InvitationService;
import com.duotodo.service.RelationService;
import java.time.LocalDate;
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
class InvitationControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private InvitationService invitationService;

    @MockBean
    private RelationService relationService;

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
        when(invitationService.create(eq(7L), eq("背单词"), any(), eq(false)))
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
        when(invitationService.find(eq("abc123"), eq(7L)))
                .thenReturn(new InvitationView("小明", "http://avatar", "背单词",
                        LocalDateTime.of(2026, 11, 21, 10, 0), false));

        mockMvc.perform(get("/api/v1/invitations/abc123").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("小明"))
                .andExpect(jsonPath("$.data.goalTitle").value("背单词"))
                .andExpect(jsonPath("$.data.joined").value(false));
    }

    @Test
    @DisplayName("查邀请码：不存在 → 40404")
    void findMissingInvitation() throws Exception {
        when(invitationService.find("nope", 7L))
                .thenThrow(new BusinessException(ErrorCode.INVITATION_NOT_FOUND));

        mockMvc.perform(get("/api/v1/invitations/nope").header("Authorization", "Bearer good-token"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40404));
    }

    @Test
    @DisplayName("接受邀请需要令牌")
    void acceptRequiresToken() throws Exception {
        mockMvc.perform(post("/api/v1/invitations/abc123/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedDaily\":true}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("令牌里的用户已不存在（重置过库）→ 401，不是外键 500")
    void ghostTokenIsRejected() throws Exception {
        when(sysUserMapper.selectById(7L)).thenReturn(null);

        mockMvc.perform(post("/api/v1/invitations/abc123/accept")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedDaily\":true}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));

        // 根本没进业务层，更不会去插一条 supervisor_id 不存在的 relation
        verifyNoInteractions(relationService);
    }

    @Test
    @DisplayName("接受邀请：返回关系与初始目标")
    void acceptReturnsRelation() throws Exception {
        when(relationService.accept(eq(7L), eq("abc123"), eq(true)))
                .thenReturn(new RelationView(7L, 9L, RelationStatus.ACTIVE, 1,
                        new GoalView(100L, "背单词", LocalDate.of(2026, 11, 14), GoalStatus.ACTIVE)));

        mockMvc.perform(post("/api/v1/invitations/abc123/accept")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedDaily\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.supervisedId").value(7))
                .andExpect(jsonPath("$.data.supervisorId").value(9))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.remainingCount").value(1))
                .andExpect(jsonPath("$.data.initialGoal.title").value("背单词"));
    }

    @Test
    @DisplayName("接受邀请：拒绝授权也能建立关系，只是没有额度")
    void acceptWithoutGrant() throws Exception {
        when(relationService.accept(eq(7L), eq("abc123"), eq(false)))
                .thenReturn(new RelationView(7L, 9L, RelationStatus.ACTIVE, 0,
                        new GoalView(100L, "背单词", LocalDate.of(2026, 11, 14), GoalStatus.ACTIVE)));

        mockMvc.perform(post("/api/v1/invitations/abc123/accept")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedDaily\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.remainingCount").value(0));
    }

    @Test
    @DisplayName("接受邀请：缺少 grantedDaily → 40001")
    void acceptRequiresGrantedField() throws Exception {
        mockMvc.perform(post("/api/v1/invitations/abc123/accept")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }
}
