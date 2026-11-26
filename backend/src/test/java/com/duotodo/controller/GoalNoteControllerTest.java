package com.duotodo.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.GoalNoteView;
import com.duotodo.security.JwtService;
import com.duotodo.service.GoalNoteService;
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

@WebMvcTest(GoalNoteController.class)
@Import(SecurityConfig.class)
class GoalNoteControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private GoalNoteService goalNoteService;

    @MockBean
    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        when(jwtService.parseUserId("good-token")).thenReturn(7L);
    }

    @Test
    @DisplayName("留言列表：返回 readAt，发送者才能看到未读/已读")
    void listReturnsReadAt() throws Exception {
        when(goalNoteService.list(7L, 100L)).thenReturn(List.of(
                new GoalNoteView(12L, true, "加油",
                        LocalDateTime.of(2026, 11, 27, 21, 3, 5),
                        LocalDateTime.of(2026, 11, 27, 21, 4, 0))));

        mockMvc.perform(get("/api/v1/goals/100/notes")
                        .header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data[0].readAt").value("2026-11-27T21:04:00"));
    }
}
