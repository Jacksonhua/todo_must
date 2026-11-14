package com.duotodo.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.GoalView;
import com.duotodo.entity.GoalStatus;
import com.duotodo.security.JwtService;
import com.duotodo.service.EventService;
import com.duotodo.service.GoalService;
import com.duotodo.service.RelationService;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RelationController.class)
@Import(SecurityConfig.class)
class RelationControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RelationService relationService;

    @MockBean
    private GoalService goalService;

    @MockBean
    private EventService eventService;

    @MockBean
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        when(jwtService.parseUserId("good-token")).thenReturn(7L);
    }

    @Test
    @DisplayName("解散关系需要令牌")
    void dissolveRequiresToken() throws Exception {
        mockMvc.perform(delete("/api/v1/relations/7/9"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("解散关系：把当前用户与有序对一起交给 Service")
    void dissolvePassesBothSides() throws Exception {
        mockMvc.perform(delete("/api/v1/relations/7/9").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0));

        verify(relationService).dissolve(7L, 7L, 9L);
    }

    @Test
    @DisplayName("非关系成员解散 → 40301")
    void dissolveByStranger() throws Exception {
        doThrow(new BusinessException(ErrorCode.NOT_RELATION_MEMBER))
                .when(relationService).dissolve(7L, 7L, 9L);

        mockMvc.perform(delete("/api/v1/relations/7/9").header("Authorization", "Bearer good-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    @DisplayName("查当前目标：返回进行中的目标")
    void currentReturnsGoal() throws Exception {
        when(goalService.currentGoal(7L, 7L, 9L))
                .thenReturn(new GoalView(100L, "背单词", LocalDate.of(2026, 11, 14), GoalStatus.ACTIVE));

        mockMvc.perform(get("/api/v1/relations/7/9/current").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("背单词"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("查当前目标：链断过时 data 为 null")
    void currentReturnsNullWhenBroken() throws Exception {
        when(goalService.currentGoal(7L, 7L, 9L)).thenReturn(null);

        mockMvc.perform(get("/api/v1/relations/7/9/current").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(org.hamcrest.Matchers.nullValue()));
    }

    @Test
    @DisplayName("补建目标：标题为空 → 40001")
    void createGoalValidatesTitle() throws Exception {
        mockMvc.perform(post("/api/v1/relations/7/9/goals")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("补建目标：标题超 20 字 → 40002")
    void createGoalRejectsTooLongTitle() throws Exception {
        mockMvc.perform(post("/api/v1/relations/7/9/goals")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"一二三四五六七八九十一二三四五六七八九十一二三\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002));
    }

    @Test
    @DisplayName("补建目标：成功返回目标")
    void createGoalReturnsGoal() throws Exception {
        when(goalService.createGoal(7L, 7L, 9L, "跑步"))
                .thenReturn(new GoalView(101L, "跑步", LocalDate.of(2026, 11, 14), GoalStatus.ACTIVE));

        mockMvc.perform(post("/api/v1/relations/7/9/goals")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"跑步\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("跑步"));
    }
}
