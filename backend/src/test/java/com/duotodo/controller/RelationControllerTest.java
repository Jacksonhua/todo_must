package com.duotodo.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.config.SecurityConfig;
import com.duotodo.security.JwtService;
import com.duotodo.service.RelationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RelationController.class)
@Import(SecurityConfig.class)
class RelationControllerTest {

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
}
