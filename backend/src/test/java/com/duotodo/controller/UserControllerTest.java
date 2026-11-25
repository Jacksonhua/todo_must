package com.duotodo.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.duotodo.config.SecurityConfig;
import com.duotodo.dto.UserProfileRequest;
import com.duotodo.dto.UserView;
import com.duotodo.service.AvatarStorage;
import com.duotodo.service.AvatarUrlResolver;
import com.duotodo.service.UserProfileService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(UserController.class)
@Import({SecurityConfig.class, AvatarUrlResolver.class})
class UserControllerTest extends AbstractControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private UserProfileService userProfileService;

    @MockBean
    private AvatarStorage avatarStorage;

    @MockBean
    private com.duotodo.security.JwtService jwtService;

    @org.junit.jupiter.api.BeforeEach
    void stubToken() {
        when(jwtService.parseUserId("good-token")).thenReturn(7L);
    }

    @Test
    @DisplayName("更新资料：返回昵称与绝对头像地址")
    void updateProfile() throws Exception {
        when(userProfileService.updateProfile(org.mockito.ArgumentMatchers.eq(7L), any(UserProfileRequest.class)))
                .thenReturn(new UserView(7L, "小明", "http://localhost/uploads/a.png"));

        mockMvc.perform(post("/api/v1/users/profile")
                        .header("Authorization", "Bearer good-token")
                        .contentType("application/json")
                        .content("{\"nickname\":\"小明\",\"avatarUrl\":\"/uploads/a.png\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("小明"))
                .andExpect(jsonPath("$.data.avatarUrl").value("http://localhost/uploads/a.png"));
    }

    @Test
    @DisplayName("昵称超长 → 40002")
    void rejectsTooLongNickname() throws Exception {
        mockMvc.perform(post("/api/v1/users/profile")
                        .header("Authorization", "Bearer good-token")
                        .contentType("application/json")
                        .content("{\"nickname\":\"" + "字".repeat(40) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002));
    }

    @Test
    @DisplayName("头像静态资源不需要令牌 —— <image src> 带不了 Authorization 头")
    void avatarStaticIsPublic() throws Exception {
        mockMvc.perform(get("/uploads/not-exist.png"))
                // 404 = 过了安全校验但文件不存在；401 就说明被拦住了
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("上传头像：返回可直接用的绝对地址")
    void uploadAvatar() throws Exception {
        when(avatarStorage.store(any())).thenReturn("/uploads/abc.png");

        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1, 2, 3});
        mockMvc.perform(multipart("/api/v1/users/avatar")
                        .file(file)
                        .header("Authorization", "Bearer good-token"))
                .andExpect(status().isOk())
                // 相对路径塞进 <image src> 会被当成包内文件，压根不联网 —— 必须给绝对地址
                .andExpect(jsonPath("$.data.url").value("http://localhost/uploads/abc.png"));

        verify(avatarStorage).store(any());
    }
}
