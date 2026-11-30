package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.api.WxMaUserService;
import cn.binarywang.wx.miniapp.bean.WxMaJscode2SessionResult;
import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.LoginRequest;
import com.duotodo.dto.LoginResponse;
import com.duotodo.dto.UserView;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.SysUserMapper;
import com.duotodo.security.JwtService;
import me.chanjar.weixin.common.error.WxError;
import me.chanjar.weixin.common.error.WxErrorException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

    private static final String OPENID = "o-abc123";
    private static final String SESSION_KEY = "session-key";

    @Mock
    private WxMaService wxMaService;

    @Mock
    private WxMaUserService wxMaUserService;

    @Mock
    private SysUserMapper sysUserMapper;

    @Mock
    private SessionKeyStore sessionKeyStore;

    @Mock
    private JwtService jwtService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        when(wxMaService.getUserService()).thenReturn(wxMaUserService);
        when(jwtService.issue(any())).thenReturn("issued-token");
        authService = new AuthService(wxMaService, sysUserMapper, sessionKeyStore, jwtService,
                new AvatarUrlResolver(new AppProperties()));
    }

    @Test
    @DisplayName("新用户登录：建用户、存 session_key、签发令牌")
    void loginCreatesUser() throws WxErrorException {
        when(wxMaUserService.getSessionInfo("code-1")).thenReturn(session());
        when(sysUserMapper.selectOne(any())).thenReturn(null);
        when(sysUserMapper.insert(any(SysUser.class))).thenAnswer(invocation -> {
            invocation.<SysUser>getArgument(0).setId(7L);
            return 1;
        });

        LoginResponse response = authService.login(new LoginRequest("code-1", "小明"));

        assertThat(response.token()).isEqualTo("issued-token");
        assertThat(response.userId()).isEqualTo(7L);
        assertThat(response.nickname()).isEqualTo("小明");
        verify(sessionKeyStore).save(OPENID, SESSION_KEY);
        verify(sysUserMapper).insert(any(SysUser.class));
    }

    @Test
    @DisplayName("同一 openid 重复登录：不重复建用户")
    void loginReusesExistingUser() throws WxErrorException {
        SysUser existing = new SysUser();
        existing.setId(9L);
        existing.setOpenid(OPENID);
        existing.setNickname("小红");
        when(wxMaUserService.getSessionInfo("code-1")).thenReturn(session());
        when(sysUserMapper.selectOne(any())).thenReturn(existing);

        LoginResponse response = authService.login(new LoginRequest("code-1", null));

        assertThat(response.userId()).isEqualTo(9L);
        assertThat(response.nickname()).isEqualTo("小红");
        verify(sysUserMapper, never()).insert(any(SysUser.class));
    }

    @Test
    @DisplayName("登录时带了新昵称 → 更新昵称")
    void loginUpdatesNickname() throws WxErrorException {
        SysUser existing = new SysUser();
        existing.setId(9L);
        existing.setNickname("旧昵称");
        when(wxMaUserService.getSessionInfo("code-1")).thenReturn(session());
        when(sysUserMapper.selectOne(any())).thenReturn(existing);

        LoginResponse response = authService.login(new LoginRequest("code-1", "新昵称"));

        assertThat(response.nickname()).isEqualTo("新昵称");
        verify(sysUserMapper).updateById(existing);
    }

    @Test
    @DisplayName("昵称留空 → 用默认昵称")
    void loginWithoutNicknameUsesDefault() throws WxErrorException {
        when(wxMaUserService.getSessionInfo("code-1")).thenReturn(session());
        when(sysUserMapper.selectOne(any())).thenReturn(null);

        authService.login(new LoginRequest("code-1", "  "));

        ArgumentCaptor<SysUser> captor = ArgumentCaptor.forClass(SysUser.class);
        verify(sysUserMapper).insert(captor.capture());
        assertThat(captor.getValue().getNickname()).isEqualTo("微信用户");
    }

    @Test
    @DisplayName("微信接口报错 → 50301")
    void wechatErrorIsBusinessError() throws WxErrorException {
        WxErrorException error = new WxErrorException(new WxError(40029, "invalid code"));
        when(wxMaUserService.getSessionInfo("bad-code")).thenThrow(error);

        assertThatThrownBy(() -> authService.login(new LoginRequest("bad-code", null)))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.WECHAT_API_ERROR);
    }

    @Test
    @DisplayName("微信返回空 → 50301")
    void emptySessionIsBusinessError() throws WxErrorException {
        when(wxMaUserService.getSessionInfo("code-1")).thenReturn(null);

        assertThatThrownBy(() -> authService.login(new LoginRequest("code-1", null)))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.WECHAT_API_ERROR);
    }

    @Test
    @DisplayName("取当前用户：令牌指向的用户已不存在 → 40101（不是 404）")
    void currentUserNotFoundMeansTokenInvalid() {
        when(sysUserMapper.selectById(7L)).thenReturn(null);

        assertThatThrownBy(() -> authService.currentUser(7L))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOKEN_INVALID);
    }

    @Test
    @DisplayName("取当前用户：返回视图里不含 openid")
    void currentUserViewHasNoOpenid() {
        SysUser user = new SysUser();
        user.setId(7L);
        user.setOpenid(OPENID);
        user.setNickname("小明");
        when(sysUserMapper.selectById(7L)).thenReturn(user);

        UserView view = authService.currentUser(7L);

        assertThat(view.userId()).isEqualTo(7L);
        assertThat(view.nickname()).isEqualTo("小明");
        assertThat(view.toString()).doesNotContain(OPENID);
    }

    private WxMaJscode2SessionResult session() {
        WxMaJscode2SessionResult result = new WxMaJscode2SessionResult();
        result.setOpenid(OPENID);
        result.setSessionKey(SESSION_KEY);
        return result;
    }
}
