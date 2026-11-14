package com.duotodo.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.common.PageResult;
import com.duotodo.dto.CommentView;
import com.duotodo.dto.EventDetailView;
import com.duotodo.dto.EventSummaryView;
import com.duotodo.dto.InteractionResult;
import com.duotodo.dto.RelationEventView;
import com.duotodo.entity.Comment;
import com.duotodo.entity.Completion;
import com.duotodo.entity.Event;
import com.duotodo.entity.Goal;
import com.duotodo.entity.Relation;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.CommentMapper;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.EventMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.RelationMapper;
import com.duotodo.mapper.SysUserMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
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
    private final RelationMapper relationMapper;
    private final SysUserMapper sysUserMapper;
    private final Clock clock;

    /**
     * 我的收件箱 —— 只返回**发给我的**事件。
     *
     * <p>按当前用户过滤在 SQL 里完成 —— 禁止"先查全量再在内存里过滤"。
     */
    public PageResult<EventSummaryView> inbox(Long userId, boolean unreadOnly, int page, int size) {
        LambdaQueryWrapper<Event> query = Wrappers.<Event>lambdaQuery()
                .eq(Event::getSupervisorId, userId)
                .orderByDesc(Event::getCreatedAt);
        if (unreadOnly) {
            query.isNull(Event::getReadAt);
        }

        Page<Event> events = eventMapper.selectPage(new Page<>(page, size), query);
        List<EventSummaryView> list = toSummaries(events.getRecords());

        return PageResult.of(list, events.getTotal(), page, size);
    }

    /**
     * 事件详情。只有收件人（监督者）能看。
     */
    public EventDetailView detail(Long userId, Long eventId) {
        Event event = requireOwnEvent(userId, eventId);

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
                comments);
    }

    /**
     * 标记已读。
     */
    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long userId, Long eventId) {
        Event event = requireOwnEvent(userId, eventId);
        if (event.getReadAt() != null) {
            return;
        }
        Event update = new Event();
        update.setId(eventId);
        update.setReadAt(LocalDateTime.now(clock));
        eventMapper.updateById(update);
    }

    /**
     * 评论 + 确认。
     *
     * <p>两件事在同一个动作里完成：
     * <ul>
     *   <li>写一条评论（内容为空就只评论不写）—— 评论是**流水**，同一事件下可以留多条</li>
     *   <li>确认 = 授权"下次还通知我"，给订阅方 +1 额度</li>
     * </ul>
     *
     * <p>**确认是幂等的**：一个事件只能被确认一次，重复提交不会重复加额度。
     * 用 {@code AND confirmed_at IS NULL} 的条件更新保证，不靠先查后写。
     */
    @Transactional(rollbackFor = Exception.class)
    public InteractionResult interact(Long userId, Long eventId, String content, boolean granted) {
        Event event = requireOwnEvent(userId, eventId);
        LocalDateTime now = LocalDateTime.now(clock);

        if (content != null && !content.isBlank()) {
            Comment comment = new Comment();
            comment.setEventId(eventId);
            comment.setSupervisorId(userId);
            comment.setContent(content);
            comment.setCreatedAt(now);
            commentMapper.insert(comment);
        }

        boolean confirmed = false;
        if (granted && eventMapper.confirmIfNotConfirmed(eventId, now) > 0) {
            // 抢到了确认权 → 授予订阅方一次额度
            relationMapper.incrementQuota(event.getSupervisedId(), event.getSupervisorId());
            confirmed = true;
        }

        return new InteractionResult(confirmed, currentQuota(event));
    }

    private Integer currentQuota(Event event) {
        Relation relation = relationMapper.selectByPair(event.getSupervisedId(), event.getSupervisorId());
        return relation == null ? null : relation.getRemainingCount();
    }

    /**
     * 关系时间线 —— 这条链上发生过的全部事件，双方都可见（含评论）。
     *
     * <p>被监督者也要能看到监督者对自己那条链的评论 —— 这是"互相监督"的另一半。
     */
    public PageResult<RelationEventView> relationTimeline(Long userId, Long supervisedId,
                                                         Long supervisorId, int page, int size) {
        requireMembership(userId, supervisedId, supervisorId);

        Page<Event> events = eventMapper.selectPage(new Page<>(page, size),
                Wrappers.<Event>lambdaQuery()
                        .eq(Event::getSupervisedId, supervisedId)
                        .eq(Event::getSupervisorId, supervisorId)
                        .orderByDesc(Event::getCreatedAt));

        Map<Long, Goal> goals = loadGoals(events.getRecords());
        Map<Long, Completion> completions = loadCompletions(events.getRecords());
        Map<Long, List<Comment>> commentsByEvent = loadComments(events.getRecords());

        List<RelationEventView> list = events.getRecords().stream()
                .map(event -> {
                    Goal goal = goals.get(event.getGoalId());
                    Completion completion = event.getCompletionId() == null
                            ? null : completions.get(event.getCompletionId());
                    return new RelationEventView(
                            event.getId(),
                            event.getType(),
                            goal == null ? "" : goal.getTitle(),
                            completion == null ? "" : completion.getNote(),
                            completion == null ? null : completion.getCompletedAt(),
                            event.getCreatedAt(),
                            event.getConfirmedAt(),
                            commentsByEvent.getOrDefault(event.getId(), List.of()).stream()
                                    .map(comment -> new CommentView(comment.getId(), comment.getContent(),
                                            comment.getCreatedAt()))
                                    .toList());
                })
                .toList();

        return PageResult.of(list, events.getTotal(), page, size);
    }

    /**
     * 段内双方都能看这条关系。
     */
    private void requireMembership(Long userId, Long supervisedId, Long supervisorId) {
        if (!Objects.equals(userId, supervisedId) && !Objects.equals(userId, supervisorId)) {
            throw new BusinessException(ErrorCode.NOT_RELATION_MEMBER);
        }
    }

    private Map<Long, List<Comment>> loadComments(List<Event> events) {
        Set<Long> eventIds = events.stream().map(Event::getId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (eventIds.isEmpty()) {
            return Map.of();
        }
        return commentMapper.selectList(Wrappers.<Comment>lambdaQuery()
                        .in(Comment::getEventId, eventIds)
                        .orderByAsc(Comment::getCreatedAt))
                .stream()
                .collect(Collectors.groupingBy(Comment::getEventId));
    }

    /**
     * 取出属于当前用户的事件。别人的事件一律 403 —— 不泄露"存在但不是你收的"这件事。
     */
    private Event requireOwnEvent(Long userId, Long eventId) {
        Event event = eventMapper.selectById(eventId);
        if (event == null) {
            throw new BusinessException(ErrorCode.EVENT_NOT_FOUND);
        }
        if (!Objects.equals(event.getSupervisorId(), userId)) {
            throw new BusinessException(ErrorCode.NOT_RELATION_MEMBER);
        }
        return event;
    }

    private List<EventSummaryView> toSummaries(List<Event> events) {
        if (events.isEmpty()) {
            return Collections.emptyList();
        }
        Map<Long, Goal> goals = loadGoals(events);
        Map<Long, Completion> completions = loadCompletions(events);
        Map<Long, SysUser> users = loadUsers(events);

        return events.stream()
                .map(event -> {
                    Goal goal = goals.get(event.getGoalId());
                    Completion completion = event.getCompletionId() == null
                            ? null : completions.get(event.getCompletionId());
                    SysUser supervised = users.get(event.getSupervisedId());
                    return new EventSummaryView(
                            event.getId(),
                            event.getType(),
                            goal == null ? "" : goal.getTitle(),
                            completion == null ? "" : completion.getNote(),
                            event.getCreatedAt(),
                            event.getReadAt(),
                            event.getConfirmedAt(),
                            supervised == null ? DEFAULT_NICKNAME : supervised.getNickname(),
                            supervised == null ? "" : supervised.getAvatarUrl());
                })
                .toList();
    }

    private Map<Long, Goal> loadGoals(List<Event> events) {
        Set<Long> ids = events.stream().map(Event::getGoalId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return goalMapper.selectList(Wrappers.<Goal>lambdaQuery().in(Goal::getId, ids))
                .stream().collect(Collectors.toMap(Goal::getId, Function.identity()));
    }

    private Map<Long, Completion> loadCompletions(List<Event> events) {
        Set<Long> ids = events.stream().map(Event::getCompletionId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return completionMapper.selectList(Wrappers.<Completion>lambdaQuery().in(Completion::getId, ids))
                .stream().collect(Collectors.toMap(Completion::getId, Function.identity()));
    }

    private Map<Long, SysUser> loadUsers(List<Event> events) {
        Set<Long> ids = events.stream().map(Event::getSupervisedId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return sysUserMapper.selectList(Wrappers.<SysUser>lambdaQuery().in(SysUser::getId, ids))
                .stream().collect(Collectors.toMap(SysUser::getId, Function.identity()));
    }
}
