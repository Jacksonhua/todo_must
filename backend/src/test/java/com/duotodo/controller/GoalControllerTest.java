package com.duotodo.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.CompleteGoalView;
import com.duotodo.dto.GoalItemView;
import com.duotodo.dto.GoalView;
import com.duotodo.entity.GoalStatus;
import com.duotodo.security.JwtService;
import com.duotodo.service.GoalService;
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

@WebMvcTest(GoalController.class)
@Import(SecurityConfig.class)
class GoalControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private GoalService goalService;

    @MockBean
    private com.duotodo.service.GoalItemService goalItemService;

    @MockBean
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        when(jwtService.parseUserId("good-token")).thenReturn(7L);
    }

    @Test
    @DisplayName("打卡需要令牌")
    void completeRequiresToken() throws Exception {
        mockMvc.perform(post("/api/v1/goals/100/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"好\",\"nextTitle\":\"跑步\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("打卡：返回打卡记录 id 与接上的下一个目标")
    void completeReturnsNextGoal() throws Exception {
        when(goalService.complete(7L, 100L, "好", "跑步", false))
                .thenReturn(new CompleteGoalView(500L,
                        new GoalView(101L, "跑步", LocalDate.of(2026, 11, 15), GoalStatus.ACTIVE)));

        mockMvc.perform(post("/api/v1/goals/100/complete")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"好\",\"nextTitle\":\"跑步\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.completionId").value(500))
                .andExpect(jsonPath("$.data.nextGoal.title").value("跑步"))
                .andExpect(jsonPath("$.data.nextGoal.dueDate").value("2026-11-15"));
    }

    @Test
    @DisplayName("打卡：下一个目标超 20 字 → 40002")
    void completeRejectsTooLongNextTitle() throws Exception {
        mockMvc.perform(post("/api/v1/goals/100/complete")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextTitle\":\"一二三四五六七八九十一二三四五六七八九十一二三\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002));
    }

    @Test
    @DisplayName("打卡：心得超 255 字 → 40002")
    void completeRejectsTooLongNote() throws Exception {
        mockMvc.perform(post("/api/v1/goals/100/complete")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"" + "字".repeat(300) + "\",\"nextTitle\":\"跑步\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002));
    }

    @Test
    @DisplayName("打卡：没填下一个目标 → 42201")
    void completeRequiresNextGoal() throws Exception {
        doThrow(new BusinessException(ErrorCode.NEXT_GOAL_REQUIRED))
                .when(goalService).complete(7L, 100L, "好", "  ", false);

        mockMvc.perform(post("/api/v1/goals/100/complete")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"好\",\"nextTitle\":\"  \"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42201));
    }

    @Test
    @DisplayName("改期：返回新的当前目标")
    void postponeReturnsNewGoal() throws Exception {
        when(goalService.postpone(7L, 100L, null, null))
                .thenReturn(new GoalView(101L, "背单词", LocalDate.of(2026, 11, 15), GoalStatus.ACTIVE));

        mockMvc.perform(post("/api/v1/goals/100/postpone")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.dueDate").value("2026-11-15"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));
    }

    @Test
    @DisplayName("改期：客户端传了日期 → 42212（日期只能服务端算）")
    void postponeRejectsClientSuppliedDate() throws Exception {
        doThrow(new BusinessException(ErrorCode.POSTPONE_ONLY_NEXT_DAY))
                .when(goalService).postpone(7L, 100L, LocalDate.of(2026, 11, 20), null);

        mockMvc.perform(post("/api/v1/goals/100/postpone")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newDueDate\":\"2026-11-20\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42212));
    }

    @Test
    @DisplayName("改期：目标还没到期 → 42212")
    void postponeRejectsNotYetDue() throws Exception {
        doThrow(new BusinessException(ErrorCode.POSTPONE_ONLY_NEXT_DAY))
                .when(goalService).postpone(7L, 100L, null, null);

        mockMvc.perform(post("/api/v1/goals/100/postpone")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42212));
    }

    @Test
    @DisplayName("改标题：返回改过的目标")
    void renameReturnsGoal() throws Exception {
        when(goalService.renameGoal(7L, 100L, "背 50 个"))
                .thenReturn(new GoalView(100L, "背 50 个", LocalDate.of(2026, 11, 15), GoalStatus.ACTIVE));

        mockMvc.perform(post("/api/v1/goals/100/title")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"背 50 个\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("背 50 个"))
                // 只改标题，到期日不动
                .andExpect(jsonPath("$.data.dueDate").value("2026-11-15"));
    }

    @Test
    @DisplayName("改标题：空标题 → 40001")
    void renameRequiresTitle() throws Exception {
        mockMvc.perform(post("/api/v1/goals/100/title")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("勾选：done=true 返回勾好的项")
    void tickItemReturnsDoneItem() throws Exception {
        when(goalItemService.setDone(7L, 100L, 500L, true))
                .thenReturn(new GoalItemView(500L, "背单词", false, false, false, true));

        mockMvc.perform(patch("/api/v1/goals/100/items/500")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(500))
                .andExpect(jsonPath("$.data.done").value(true));
    }

    @Test
    @DisplayName("勾选：已完成的项不能取消 → 409 / 40906")
    void cannotUncheckDoneItem() throws Exception {
        doThrow(new BusinessException(ErrorCode.GOAL_ITEM_ALREADY_DONE))
                .when(goalItemService).setDone(7L, 100L, 500L, false);

        mockMvc.perform(patch("/api/v1/goals/100/items/500")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"done\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40906));
    }

    @Test
    @DisplayName("打卡：还没到期 → 42211")
    void completeRejectsFutureGoal() throws Exception {
        doThrow(new BusinessException(ErrorCode.GOAL_NOT_DUE_YET))
                .when(goalService).complete(7L, 100L, null, "跑步", false);

        mockMvc.perform(post("/api/v1/goals/100/complete")
                        .header("Authorization", "Bearer good-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nextTitle\":\"跑步\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value(42211));
    }
}
