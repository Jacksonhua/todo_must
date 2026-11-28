package com.duotodo.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.common.PageResult;
import com.duotodo.common.PushTemplate;
import com.duotodo.dto.CommentView;
import com.duotodo.dto.EventDetailView;
import com.duotodo.dto.EventSummaryView;
import com.duotodo.dto.InteractionResult;
import com.duotodo.entity.Comment;
import com.duotodo.entity.Completion;
import com.duotodo.entity.Event;
import com.duotodo.entity.EventType;
import com.duotodo.entity.Goal;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.CommentMapper;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.SysUserMapper;
import com.duotodo.mapper.UserPushQuotaMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 事件：收件箱、详情、已读。
 */
@Service
@RequiredArgsConstructor
public class EventService {

    private static final String DEFAULT_NICKNAME = "微信用户";

    private final EventMapper eventMapper;
    private final GoalMapper goalMapper;
    private final CompletionMapper completionMapper;
    private final CommentMapper commentMapper;
    private final UserPushQuotaMapper userPushQuotaMapper;
    private final SysUserMapper sysUserMapper;
    private final EventLookups lookups;
    private final Clock clock;

    /**
     * 我的收件箱 —— 只返回**发给我的**事件。
     *
     * <p>按 {@code receiver_id} 过滤，不是 {@code supervisor_id}：被监督者也能收提醒
     * （21:00、邀请被接受），旧口径会让他永远看到空收件箱。
     * 过滤在 SQL 里完成 —— 禁止"先查全量再在内存里过滤"。
     */
    public PageResult<EventSummaryView> inbox(Long userId, boolean unreadOnly, int page, int size) {
        LambdaQueryWrapper<Event> query = Wrappers.<Event>lambdaQuery()
                .eq(Event::getReceiverId, userId)
                .orderByDesc(Event::getCreatedAt);
        if (unreadOnly) {
            query.isNull(Event::getReadAt);
        }

        Page<Event> events = eventMapper.selectPage(new Page<>(page, size), query);
        List<EventSummaryView> list = toSummaries(events.getRecords());

        return PageResult.of(list, events.getTotal(), page, size);
    }

    /**
     * 收件箱角标：我作为监督者还没确认的待处理事件数。
     *
     * <p>按「待处理」算，不是按「未读」—— 看过了但没确认，仍然是有事没做完。
     */
    public int pendingCount(Long userId) {
        return eventMapper.countPending(userId,
                EventType.COMPLETED.getCode(), EventType.NOT_COMPLETED.getCode(),
                EventType.POSTPONED.getCode());
    }

    /**
     * 事件详情。**段内双方都能看**：监督者看完要评论/确认，被监督者看完只是读。
     *
     * <p>{@code canInteract} 只有监督者为 true —— 被监督者不能给自己确认、也不能
     * 替监督者写评论。
     */
    public EventDetailView detail(Long userId, Long eventId) {
        Event event = requireMemberEvent(userId, eventId);

        Goal goal = goalMapper.selectById(event.getGoalId());
        Completion completion = event.getCompletionId() == null
                ? null : completionMapper.selectById(event.getCompletionId());
        SysUser supervised = sysUserMapper.selectById(event.getSupervisedId());
        List<CommentView> comments = commentMapper.selectList(Wrappers.<Comment>lambdaQuery()
                        .eq(Comment::getEventId, eventId)
                        .orderByAsc(Comment::getCreatedAt))
                .stream()
                .map(comment -> new CommentView(comment.getId(), comment.getContent(), comment.getCreatedAt()))
                .toList();

        return new EventDetailView(
                event.getId(),
                event.getType(),
                goal == null ? "" : goal.getTitle(),
                completion == null ? "" : completion.getNote(),
                completion == null ? null : completion.getCompletedAt(),
                event.getCreatedAt(),
                event.getReadAt(),
                event.getConfirmedAt(),
                supervised == null ? DEFAULT_NICKNAME : supervised.getNickname(),
                supervised == null ? "" : supervised.getAvatarUrl(),
                comments,
                // 只有「收件人 = 我」且「我是监督者」才能评论/确认
                Objects.equals(event.getSupervisorId(), userId)
                        && Objects.equals(event.getReceiverId(), userId),
                goal == null ? null : goal.getCompletedAt(),
                isLateCompletion(event, goal),
                event.getReason());
    }

    /**
     * 标记已读。收件人的已读写 {@code readAt}；非收件人（看「对方回应」的那一方）
     * 写 {@code counterpartReadAt} —— 谁点的就写谁那一列。
     */
    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long userId, Long eventId) {
        Event event = requireMemberEvent(userId, eventId);

        Event update = new Event();
        update.setId(eventId);
        if (Objects.equals(event.getReceiverId(), userId)) {
            if (event.getReadAt() != null) {
                return;
            }
            update.setReadAt(LocalDateTime.now(clock));
        } else {
            if (event.getCounterpartReadAt() != null) {
                return;
            }
            update.setCounterpartReadAt(LocalDateTime.now(clock));
        }
        eventMapper.updateById(update);
    }

    /**
     * 评论 + 确认。
     *
     * <p>两件事在同一个动作里完成：
     * <ul>
     *   <li>写一条评论（内容为空就只评论不写）—— 评论是**流水**，同一事件下可以留多条</li>
     *   <li>把事件标成「已处理」（{@code confirmed_at}）—— 评论/确认都算处理过</li>
     *   <li>额度 +1 **只在真的授权时**（{@code grantedDaily=true}）</li>
     * </ul>
     *
     * <p>为什么「处理完」和「额度」要拆开：微信一次性订阅必须用户授权，
     * 但没配模板、或者用户拒绝授权时，待办也必须能消掉 —— 否则角标永远清不掉。
     * 没授权就不加额度，账不会假。
     *
     * <p>**处理是幂等的**：一个事件只能处理一次，重复提交不会重复加额度。
     * 用 {@code AND confirmed_at IS NULL} 的条件更新保证，不靠先查后写。
     */
    @Transactional(rollbackFor = Exception.class)
    public InteractionResult interact(Long userId, Long eventId, String content, boolean grantedDaily) {
        Event event = requireSupervisorEvent(userId, eventId);
        LocalDateTime now = LocalDateTime.now(clock);

        boolean commented = false;
        if (content != null && !content.isBlank()) {
            Comment comment = new Comment();
            comment.setEventId(eventId);
            comment.setSupervisorId(userId);
            comment.setContent(content);
            comment.setCreatedAt(now);
            commentMapper.insert(comment);
            commented = true;
        }

        // 21:00 那条「未完成」已经被同一目标后来的补打卡结案：
        // 监督者还可以评论，但**不再确认**（确认 = 授权一次订阅，不该给过期的提醒补额度）
        boolean resolvedMissed = event.getType() == EventType.NOT_COMPLETED
                && isGoalCompleted(event.getGoalId());

        // 评论也算「处理过」：先把待办清掉；额度只跟真正的授权走
        boolean handled = !resolvedMissed
                && eventMapper.confirmIfNotConfirmed(eventId, now, event.getReceiverId()) > 0;

        boolean confirmed = false;
        if (handled && grantedDaily) {
            // 真的拿到了订阅授权 → 给确认者（监督者）自己的 daily 额度 +1
            userPushQuotaMapper.increment(event.getSupervisorId(), PushTemplate.DAILY.getKey());
            confirmed = true;
        }

        // 有新评论或新确认 → 被监督者那边重新变成未读（"对方回应"的红点）
        if (commented || confirmed) {
            eventMapper.resetCounterpartRead(eventId);
        }

        return new InteractionResult(confirmed, currentQuota(event));
    }

    /**
     * 被监督者收到的「对方回应」在 {@link FeedbackService} —— 视角和收件箱相反，不混在这里。
     */
    private Integer currentQuota(Event event) {
        return userPushQuotaMapper.countOrZero(event.getSupervisorId(), PushTemplate.DAILY);
    }

    private boolean isGoalCompleted(Long goalId) {
        Goal goal = goalMapper.selectById(goalId);
        return goal != null && goal.getCompletedAt() != null;
    }

    /**
     * 取出**发给我的、而且我是监督者的**事件。评论/确认只能用这个。
     *
     * <p>两个条件都要：被监督者不能替对方确认；监督者也不能确认那条发给被监督者的提醒
     * （比如 21:00 的自提醒）—— 那不是给他处理的东西。
     */
    private Event requireSupervisorEvent(Long userId, Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            throw new BusinessException(ErrorCode.EVENT_NOT_FOUND);
        }
        if (!Objects.equals(event.getSupervisorId(), userId)
                || !Objects.equals(event.getReceiverId(), userId)) {
            throw new BusinessException(ErrorCode.NOT_RELATION_MEMBER);
        }
        return event;
    }

    /**
     * 取出段内成员（被监督者或监督者）的事件。看详情/标记已读用这个。
     *
     * <p>别人的事件一律 403 —— 不泄露"存在但不是你的"这件事。
     */
    private Event requireMemberEvent(Long userId, Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            throw new BusinessException(ErrorCode.EVENT_NOT_FOUND);
        }
        boolean member = Objects.equals(event.getSupervisorId(), userId)
                || Objects.equals(event.getSupervisedId(), userId);
        if (!member) {
            throw new BusinessException(ErrorCode.NOT_RELATION_MEMBER);
        }
        return event;
    }

    private List<EventSummaryView> toSummaries(List<Event> events) {
        if (events.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, Goal> goals = lookups.goals(events);
        Map<Long, Completion> completions = lookups.completions(events);
        Map<Long, SysUser> supervisedUsers = lookups.supervisedUsers(events);
        // 收件人是被监督者的那些行（自提醒 / 邀请被接受），对方是监督者 —— 单独一批查出来
        Set<Long> supervisorIds = events.stream()
                .filter(event -> !Objects.equals(event.getReceiverId(), event.getSupervisorId()))
                .map(Event::getSupervisorId)
                .collect(Collectors.toSet());
        Map<Long, SysUser> supervisorUsers = lookups.users(supervisorIds);

        return events.stream()
                .map(event -> {
                    Goal goal = goals.get(event.getGoalId());
                    Completion completion = event.getCompletionId() == null
                            ? null : completions.get(event.getCompletionId());
                    SysUser counterpart = counterpartOf(event, supervisedUsers, supervisorUsers);
                    return new EventSummaryView(
                            event.getId(),
                            event.getType(),
                            goal == null ? "" : goal.getTitle(),
                            completion == null ? "" : completion.getNote(),
                            event.getCreatedAt(),
                            event.getReadAt(),
                            event.getConfirmedAt(),
                            counterpart == null ? DEFAULT_NICKNAME : counterpart.getNickname(),
                            counterpart == null ? "" : counterpart.getAvatarUrl(),
                            goal == null ? null : goal.getCompletedAt(),
                            isLateCompletion(event, goal),
                            event.getReceiverId(),
                            // 只有发给监督者的行才是「等我处理」；自提醒是消息
                            Objects.equals(event.getReceiverId(), event.getSupervisorId()),
                            event.getReason());
                })
                .toList();
    }

    /**
     * 「对方」是相对收件人说的：发给监督者的行，对方是被监督者；发给被监督者的行，对方是监督者。
     */
    private SysUser counterpartOf(Event event, Map<Long, SysUser> supervisedUsers,
                                  Map<Long, SysUser> supervisorUsers) {
        if (Objects.equals(event.getReceiverId(), event.getSupervisorId())) {
            return supervisedUsers.get(event.getSupervisedId());
        }
        return supervisorUsers.get(event.getSupervisorId());
    }

    /**
     * 完成事件是不是「补打卡」：完成时刻晚于到期日当天 21:00。
     *
     * <p>21:00 之后补上的会先有一条「未完成」事件，再来一条这个 —— 两条都要推送、
     * 都要各自确认（每条推送一次授权），但文案上要能区分开。
     */
    private static boolean isLateCompletion(Event event, Goal goal) {
        if (event.getType() != EventType.COMPLETED || goal == null) {
            return false;
        }
        LocalDateTime completedAt = goal.getCompletedAt();
        return completedAt != null
                && goal.getDueDate() != null
                && completedAt.isAfter(goal.getDueDate().atTime(21, 0));
    }
}
