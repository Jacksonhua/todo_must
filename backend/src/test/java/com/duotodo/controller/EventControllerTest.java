package com.duotodo.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.common.PageResult;
import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.CommentView;
import com.duotodo.dto.EventDetailView;
import com.duotodo.dto.EventSummaryView;
import com.duotodo.dto.FeedbackView;
import com.duotodo.dto.InteractionResult;
import com.duotodo.entity.EventType;
import com.duotodo.security.JwtService;
import com.duotodo.service.EventService;
import com.duotodo.service.FeedbackService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(EventController.class)
@Import(SecurityConfig.class)
class EventControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EventService eventService;

    @MockBean
    private FeedbackService feedbackService;

    @MockBean
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        when(jwtService.parseUserId("good-token")).thenReturn(9L);
    }

    @Test
    @DisplayName("收件箱需要令牌")
    void inboxRequiresToken() throws Exception {
        mockMvc.perform(get("/api/v1/events"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(40101));
    }

    @Test
    @DisplayName("收件箱：返回分页结果")
    void inboxReturnsPage() throws Exception {
        when(eventService.inbox(9L, true, 1, 20)).thenReturn(PageResult.of(
                List.of(new EventSummaryView(300L, EventType.COMPLETED, "背单词", "好",
                        LocalDateTime.of(2026, 11, 14, 10, 0), null, null, "小红", "",
                        LocalDateTime.of(2026, 11, 14, 10, 0), false, 9L, true, null)), 1, 1, 20));

        mockMvc.perform(get("/api/v1/events").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.list[0].goalTitle").value("背单词"))
                .andExpect(jsonPath("$.data.list[0].type").value("COMPLETED"));
    }

    @Test
    @DisplayName("收件箱：分页参数越界 → 400")
    void inboxRejectsBadPaging() throws Exception {
        mockMvc.perform(get("/api/v1/events?size=999").header("Authorization", "Bearer good-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40003));
    }

    @Test
    @DisplayName("角标：待处理 + 对方回应未读")
    void badgeReturnsCounts() throws Exception {
        when(eventService.pendingCount(9L)).thenReturn(2);
        when(feedbackService.unreadCount(9L)).thenReturn(1);

        mockMvc.perform(get("/api/v1/events/badge").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pendingCount").value(2))
                .andExpect(jsonPath("$.data.feedbackUnreadCount").value(1));
    }

    @Test
    @DisplayName("事件详情：返回目标、心得与评论")
    void detailReturnsEvent() throws Exception {
        when(eventService.detail(9L, 300L)).thenReturn(new EventDetailView(300L, EventType.COMPLETED,
                "背单词", "好", LocalDateTime.of(2026, 11, 14, 10, 0), LocalDateTime.of(2026, 11, 14, 10, 0),
                null, null, "小红", "",
                List.of(new CommentView(900L, "厉害", LocalDateTime.of(2026, 11, 14, 11, 0))), true,
                LocalDateTime.of(2026, 11, 14, 10, 0), false, null));

        mockMvc.perform(get("/api/v1/events/300").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.goalTitle").value("背单词"))
                .andExpect(jsonPath("$.data.canInteract").value(true))
                .andExpect(jsonPath("$.data.comments[0].content").value("厉害"));
    }

    @Test
    @DisplayName("对方回应：返回监督者昵称与评论")
    void feedbackReturnsResponses() throws Exception {
        when(feedbackService.feedback(9L, 50)).thenReturn(List.of(new FeedbackView(
                300L, EventType.COMPLETED, "背单词",
                LocalDateTime.of(2026, 11, 14, 10, 0), LocalDateTime.of(2026, 11, 14, 11, 0),
                null, "小明", "",
                List.of(new CommentView(900L, "厉害", LocalDateTime.of(2026, 11, 14, 11, 0))))));

        mockMvc.perform(get("/api/v1/events/feedback").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].supervisorNickname").value("小明"))
                .andExpect(jsonPath("$.data[0].confirmedAt").value("2026-11-14T11:00:00"))
                .andExpect(jsonPath("$.data[0].comments[0].content").value("厉害"));
    }

    @Test
    @DisplayName("对方回应：size 越界 → 40003")
    void feedbackRejectsBadSize() throws Exception {
        mockMvc.perform(get("/api/v1/events/feedback?size=999").header("Authorization", "Bearer good-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40003));
    }

    @Test
    @DisplayName("标记已读")
    void markRead() throws Exception {
        mockMvc.perform(post("/api/v1/events/300/read").header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk());

        verify(eventService).markRead(9L, 300L);
    }

    @Test
    @DisplayName("标记已读：别人的事件 → 40301")
    void markReadRejectsOtherSupervisor() throws Exception {
        doThrow(new BusinessException(ErrorCode.NOT_RELATION_MEMBER))
                .when(eventService).markRead(9L, 300L);

        mockMvc.perform(post("/api/v1/events/300/read").header("Authorization", "Bearer good-token"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(40301));
    }

    @Test
    @DisplayName("评论并确认：返回是否首次确认与剩余额度")
    void interactReturnsResult() throws Exception {
        when(eventService.interact(9L, 300L, "厉害", true)).thenReturn(new InteractionResult(true, 2));

        mockMvc.perform(post("/api/v1/events/300/interactions")
                        .header("Authorization", "Bearer good-token")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"厉害\",\"grantedDaily\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.confirmed").value(true))
                .andExpect(jsonPath("$.data.remainingCount").value(2));
    }

    @Test
    @DisplayName("评论并确认：缺少 grantedDaily → 40001")
    void interactRequiresGranted() throws Exception {
        mockMvc.perform(post("/api/v1/events/300/interactions")
                        .header("Authorization", "Bearer good-token")
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"厉害\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }
}
