package com.duotodo.service;

import com.duotodo.common.AppProperties;
import com.duotodo.common.PushTemplate;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.InvitationCodeView;
import com.duotodo.dto.InvitationView;
import com.duotodo.dto.GoalItemRequest;
import com.duotodo.entity.Invitation;
import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.InvitationMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.SysUserMapper;
import com.duotodo.mapper.UserPushQuotaMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final UserPushQuotaMapper userPushQuotaMapper;
    private final RelationMapper relationMapper;
    private final InvitationCodeGenerator codeGenerator;
    private final AvatarUrlResolver avatarUrlResolver;
    private final ObjectMapper objectMapper;
    private final AppProperties appProperties;
    private final Clock clock;

    /**
     * 生成一个邀请码，同时带上被监督者的第一个目标（和可选的清单）。
     *
     * <p>被监督者在这**同一次点击**里申请了两个模板（daily + break），所以授权结果也一起带上来：
     * 他才是之后要收「21:00 提醒」和「邀请被接受」的人，也是断卡时要被通知的人。
     * 授权失败不影响邀请码生成，只是不加额度。
     */
    @Transactional(rollbackFor = Exception.class)
    public InvitationCodeView create(Long supervisedId, String title, List<GoalItemRequest> items,
                                     boolean grantedDaily, boolean grantedBreak) {
        grantQuota(supervisedId, grantedDaily, grantedBreak);
        LocalDateTime expiresAt = computeExpiresAt();
        String itemsJson = serializeItems(items);
        for (int attempt = 1; attempt <= MAX_GENERATE_ATTEMPTS; attempt++) {
            Invitation invitation = new Invitation();
            invitation.setCode(codeGenerator.generate());
            invitation.setSupervisedId(supervisedId);
            invitation.setGoalTitle(title);
            invitation.setItemsJson(itemsJson);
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
     * 按授权结果给用户加额度：一次点击可以同时申请两个模板，所以分开加。
     */
    private void grantQuota(Long userId, boolean grantedDaily, boolean grantedBreak) {
        if (grantedDaily) {
            userPushQuotaMapper.increment(userId, PushTemplate.DAILY.getKey());
        }
        if (grantedBreak) {
            userPushQuotaMapper.increment(userId, PushTemplate.BREAK.getKey());
        }
    }

    /**
     * 把邀请里带的清单还原成请求对象，接受邀请时用来初始化第一条目标。
     *
     * <p>解析失败就当成"没有清单"——一条坏的邀请数据不该让人建不了关系。
     */
    public List<GoalItemRequest> itemsOf(Invitation invitation) {
        String json = invitation.getItemsJson();
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json,
                    objectMapper.getTypeFactory().constructCollectionType(List.class, GoalItemRequest.class));
        } catch (JsonProcessingException ex) {
            log.warn("邀请码里的清单解析失败，按空清单处理");
            return List.of();
        }
    }

    private String serializeItems(List<GoalItemRequest> items) {
        if (items == null || items.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(items);
        } catch (JsonProcessingException ex) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "清单格式不合法");
        }
    }

    /**
     * 查邀请码详情（分享卡片落地页）。
     *
     * <p>已接受过的码分三种：
     * <ul>
     *   <li>我接受过、关系还在 → {@code joined = true}，前端直接回首页；</li>
     *   <li>我接受过、关系已结束 → 40907，落地页提示让被监督者重新邀请；</li>
     *   <li>别人接受过 → 40902。</li>
     * </ul>
     */
    public InvitationView find(String code, Long userId) {
        Invitation invitation = load(code);
        boolean joined = false;
        if (invitation.getUsedBy() != null) {
            if (!invitation.getUsedBy().equals(userId)) {
                throw new BusinessException(ErrorCode.INVITATION_ALREADY_USED);
            }
            if (!hasActiveRelation(invitation.getSupervisedId(), userId)) {
                throw new BusinessException(ErrorCode.INVITATION_RELATION_ENDED);
            }
            // 关系还在：过期与否都不影响 —— 他已经在这段关系里了
            joined = true;
        } else if (!invitation.getExpiresAt().isAfter(now())) {
            throw new BusinessException(ErrorCode.INVITATION_EXPIRED);
        }
        SysUser inviter = sysUserMapper.selectById(invitation.getSupervisedId());
        return new InvitationView(
                inviter == null ? DEFAULT_NICKNAME : inviter.getNickname(),
                inviter == null ? "" : avatarUrlResolver.toAbsolute(inviter.getAvatarUrl()),
                invitation.getGoalTitle(),
                invitation.getExpiresAt(),
                joined);
    }

    /**
     * 清理「过期 + 没人接受」的邀请码。
     *
     * <p>用过的邀请码是历史（谁在什么时候接受了谁的邀请），**不删**。
     * 每天 03:00 跑一次（{@code app.schedule.invitation-cleanup-cron}）。
     */
    @Scheduled(cron = "${app.schedule.invitation-cleanup-cron}")
    @Transactional(rollbackFor = Exception.class)
    public int cleanupExpired() {
        int deleted = invitationMapper.deleteExpiredUnused(now());
        if (deleted > 0) {
            log.info("清理过期邀请码 {} 条", deleted);
        }
        return deleted;
    }

    /**
     * 按码取邀请，不管状态；不存在就 40404。
     */
    public Invitation load(String code) {
        Invitation invitation = invitationMapper.selectById(code);
        if (invitation == null) {
            throw new BusinessException(ErrorCode.INVITATION_NOT_FOUND);
        }
        return invitation;
    }

    /**
     * 校验一个邀请码**可用**：没人接受过、没过期，原样返回。
     *
     * <p>注意"没人接受过"只是**读**出来的状态 —— 真正的占用靠
     * {@link com.duotodo.mapper.InvitationMapper#markUsed} 的条件更新，
     * 否则两个人同时点"接受"会各建一段关系。
     */
    public Invitation requireUsable(Invitation invitation) {
        if (invitation.getUsedBy() != null) {
            throw new BusinessException(ErrorCode.INVITATION_ALREADY_USED);
        }
        if (!invitation.getExpiresAt().isAfter(now())) {
            throw new BusinessException(ErrorCode.INVITATION_EXPIRED);
        }
        return invitation;
    }

    private boolean hasActiveRelation(Long supervisedId, Long supervisorId) {
        Relation relation = relationMapper.selectByPair(supervisedId, supervisorId, RelationStatus.ACTIVE);
        return relation != null;
    }

    /**
     * 邀请码截止时间：今天之后第 {@code expireDays} 天的 00:00。
     *
     * <p>配置为 1 就是「仅今天有效」—— 不能按创建时间加 N×24 小时，
     * 否则 23:50 生成的码会活到明天，而它带的是今天的目标。
     */
    private LocalDateTime computeExpiresAt() {
        return LocalDate.now(clock).plusDays(appProperties.getInvite().getExpireDays()).atStartOfDay();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
