package com.duotodo.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.AsSupervisedView;
import com.duotodo.dto.AsSupervisorView;
import com.duotodo.dto.BrokenRelationView;
import com.duotodo.dto.GoalView;
import com.duotodo.dto.MyRelationsView;
import com.duotodo.entity.GoalStatus;
import com.duotodo.security.JwtService;
import com.duotodo.service.RelationService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MeController.class)
@Import(SecurityConfig.class)
class MeControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private RelationService relationService;

    @MockBean
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        when(jwtService.parseUserId("good-token")).thenReturn(7L);
    }

    @Test
    @DisplayName("没带令牌 → 401")
    void requiresToken() throws Exception {
        mockMvc.perform(get("/api/v1/me/relations"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("返回两组关系")
    void returnsBothGroups() throws Exception {
        when(relationService.listMyRelations(7L)).thenReturn(new MyRelationsView(
                List.of(new AsSupervisedView(9L, "小明", "http://a",
                        new GoalView(100L, "背单词", LocalDate.of(2026, 11, 14), GoalStatus.ACTIVE), 3, 1, 2L, 5, null)),
                List.of(new AsSupervisorView(8L, 7L, "小红", "", null, 2, 1L, 3, 5, 2, 4L, 5, null)),
                List.of(new BrokenRelationView(7L, 9L, "小明", "", true, 1, 6, null))));

        mockMvc.perform(get("/api/v1/me/relations").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.asSupervised[0].supervisorNickname").value("小明"))
                .andExpect(jsonPath("$.data.asSupervised[0].currentGoal.title").value("背单词"))
                .andExpect(jsonPath("$.data.asSupervisor[0].supervisorId").value(7))
                .andExpect(jsonPath("$.data.asSupervisor[0].remainingCount").value(2))
                .andExpect(jsonPath("$.data.asSupervisor[0].unreadCount").value(1))
                .andExpect(jsonPath("$.data.asSupervisor[0].daysSinceLastCheckin").value(3))
                // 首页卡片上的「2/5」
                .andExpect(jsonPath("$.data.asSupervised[0].itemTotal").value(3))
                .andExpect(jsonPath("$.data.asSupervised[0].itemDone").value(1))
                .andExpect(jsonPath("$.data.asSupervisor[0].itemTotal").value(5))
                .andExpect(jsonPath("$.data.asSupervisor[0].itemDone").value(2))
                .andExpect(jsonPath("$.data.asSupervised[0].unreadNoteCount").value(2))
                .andExpect(jsonPath("$.data.asSupervisor[0].unreadNoteCount").value(4));
    }
}
