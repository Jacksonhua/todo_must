package com.duotodo.service;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.InvitationCodeView;
import com.duotodo.dto.InvitationView;
import com.duotodo.entity.Invitation;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.InvitationMapper;
import com.duotodo.mapper.SysUserMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * 邀请码的生成与查询。
 *
 * <p>接受邀请（建立关系 + 创建初始目标 + 额度 +1）在 {@link RelationService}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InvitationService {

    /** 邀请码撞码时的重试次数。96 位熵下几乎不可能发生，但真发生了不该让用户看到 500。 */
    private static final int MAX_GENERATE_ATTEMPTS = 3;

    private static final String DEFAULT_NICKNAME = "微信用户";

    private final InvitationMapper invitationMapper;
    private final SysUserMapper sysUserMapper;
    private final InvitationCodeGenerator codeGenerator;
    private final AvatarUrlResolver avatarUrlResolver;
    private final AppProperties appProperties;
    private final Clock clock;

    /**
     * 生成一个邀请码，同时带上被监督者的第一个目标。
     */
    public InvitationCodeView create(Long supervisedId, String title) {
        LocalDateTime expiresAt = now().plusDays(appProperties.getInvite().getExpireDays());
        for (int attempt = 1; attempt <= MAX_GENERATE_ATTEMPTS; attempt++) {
            Invitation invitation = new Invitation();
            invitation.setCode(codeGenerator.generate());
            invitation.setSupervisedId(supervisedId);
            invitation.setGoalTitle(title);
            invitation.setExpiresAt(expiresAt);
            try {
                invitationMapper.insert(invitation);
                return new InvitationCodeView(invitation.getCode(), expiresAt, title);
            } catch (DuplicateKeyException ex) {
                log.warn("邀请码撞码，第 {} 次重试", attempt);
                if (attempt == MAX_GENERATE_ATTEMPTS) {
                    throw ex;
                }
            }
        }
        throw new IllegalStateException("邀请码生成失败");
    }

    /**
     * 查邀请码详情（分享卡片落地页）。
     */
    public InvitationView find(String code) {
        Invitation invitation = loadUsable(code);
        SysUser inviter = sysUserMapper.selectById(invitation.getSupervisedId());
        return new InvitationView(
                inviter == null ? DEFAULT_NICKNAME : inviter.getNickname(),
                inviter == null ? "" : avatarUrlResolver.toAbsolute(inviter.getAvatarUrl()),
                invitation.getGoalTitle(),
                invitation.getExpiresAt());
    }

    /**
     * 取一个**可用**的邀请码：存在、没人接受过、没过期。
     *
     * <p>注意"没人接受过"只是**读**出来的状态 —— 真正的占用靠
     * {@link com.duotodo.mapper.InvitationMapper#markUsed} 的条件更新，
     * 否则两个人同时点"接受"会各建一段关系。
     */
    public Invitation loadUsable(String code) {
        Invitation invitation = invitationMapper.selectById(code);
        if (invitation == null) {
            throw new BusinessException(ErrorCode.INVITATION_NOT_FOUND);
        }
        if (invitation.getUsedBy() != null) {
            throw new BusinessException(ErrorCode.INVITATION_ALREADY_USED);
        }
        if (!invitation.getExpiresAt().isAfter(now())) {
            throw new BusinessException(ErrorCode.INVITATION_EXPIRED);
        }
        return invitation;
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
