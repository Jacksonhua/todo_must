package com.duotodo.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.config.SecurityConfig;
import com.duotodo.service.AvatarContent;
import com.duotodo.service.AvatarStorage;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AvatarFileController.class)
@Import(SecurityConfig.class)
class AvatarFileControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AvatarStorage avatarStorage;

    @MockBean
    private com.duotodo.security.JwtService jwtService;

    @Test
    @DisplayName("头像不需要令牌，直接回图片字节")
    void servesAvatarWithoutToken() throws Exception {
        when(avatarStorage.load("a.png"))
                .thenReturn(new AvatarContent(new ByteArrayInputStream(new byte[] {1, 2, 3}), "image/png", 3));

        mockMvc.perform(get("/uploads/a.png"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().longValue("Content-Length", 3))
                .andExpect(header().string("Cache-Control",
                        "max-age=31536000, public, immutable"))
                .andExpect(content().bytes(new byte[] {1, 2, 3}));
    }

    @Test
    @DisplayName("对象不存在 → 404，不是 500")
    void missingAvatarIs404() throws Exception {
        when(avatarStorage.load("missing.png")).thenReturn(null);

        mockMvc.perform(get("/uploads/missing.png"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40400));
    }

    @Test
    @DisplayName("TOS 读失败 → 50303")
    void storageFailureIs503() throws Exception {
        when(avatarStorage.load("broken.png"))
                .thenThrow(new BusinessException(ErrorCode.AVATAR_STORAGE_UNAVAILABLE));

        mockMvc.perform(get("/uploads/broken.png"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(50303));
    }
}
