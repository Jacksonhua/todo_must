package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.UserProfileRequest;
import com.duotodo.dto.UserView;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.SysUserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class UserProfileServiceTest {

    @Mock
    private SysUserMapper sysUserMapper;

    private UserProfileService service;

    @BeforeEach
    void setUp() {
        service = new UserProfileService(sysUserMapper, new AppProperties(),
                new AvatarUrlResolver(new AppProperties()));
    }

    @Test
    @DisplayName("更新昵称与头像")
    void updatesProfile() {
        SysUser user = user();
        when(sysUserMapper.selectById(7L)).thenReturn(user);

        UserView view = service.updateProfile(7L, new UserProfileRequest("小明", "/uploads/abc.png"));

        assertThat(view.nickname()).isEqualTo("小明");
        assertThat(view.avatarUrl()).isEqualTo("/uploads/abc.png");
        verify(sysUserMapper).updateById(user);
    }

    @Test
    @DisplayName("昵称留空就不改")
    void keepsNicknameWhenBlank() {
        SysUser user = user();
        when(sysUserMapper.selectById(7L)).thenReturn(user);

        UserView view = service.updateProfile(7L, new UserProfileRequest("  ", null));

        assertThat(view.nickname()).isEqualTo("旧昵称");
    }

    @Test
    @DisplayName("前端回传绝对地址 → 入库时还原成相对路径（换域名不作废）")
    void storesAbsoluteAvatarAsRelative() {
        SysUser user = user();
        when(sysUserMapper.selectById(7L)).thenReturn(user);

        service.updateProfile(7L, new UserProfileRequest("小明", "http://192.168.1.4:8080/uploads/abc.png"));

        assertThat(user.getAvatarUrl()).isEqualTo("/uploads/abc.png");
    }

    @Test
    @DisplayName("路径里带 .. 一律拒绝 —— 防目录穿越")
    void rejectsPathTraversal() {
        SysUser user = user();
        when(sysUserMapper.selectById(7L)).thenReturn(user);

        assertThatThrownBy(() -> service.updateProfile(7L, new UserProfileRequest("小明", "/uploads/../application.yml")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_PATH_INVALID);
    }

    @Test
    @DisplayName("头像路径必须是服务端发出去的 → 42209")
    void rejectsForeignAvatarUrl() {
        SysUser user = user();
        when(sysUserMapper.selectById(7L)).thenReturn(user);

        assertThatThrownBy(() -> service.updateProfile(7L, new UserProfileRequest("小明", "https://evil.com/x.png")))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_PATH_INVALID);
    }

    @Test
    @DisplayName("用户不存在 → 40101（令牌失效，让客户端重新登录）")
    void userNotFoundMeansTokenInvalid() {
        when(sysUserMapper.selectById(any())).thenReturn(null);

        assertThatThrownBy(() -> service.updateProfile(7L, new UserProfileRequest("小明", null)))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    private SysUser user() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setNickname("旧昵称");
        user.setAvatarUrl("");
        return user;
    }
}
