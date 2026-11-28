package com.duotodo.service;

import com.duotodo.dto.CommentView;
import com.duotodo.dto.FeedbackView;
import com.duotodo.entity.Comment;
import com.duotodo.entity.Event;
import com.duotodo.entity.Goal;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.EventMapper;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 被监督者收到的「对方回应」：监督者评论过或确认过的事件。
 *
 * <p>单独一个 Service 是因为它的**视角和收件箱相反**：收件箱是"发给我的"，
 * 这里是"别人对我做的"。混在 {@code EventService} 里容易把两边的权限判断搞混。
 */
@Service
@RequiredArgsConstructor
public class FeedbackService {

    private static final String DEFAULT_NICKNAME = "微信用户";

    private final EventMapper eventMapper;
    private final EventLookups lookups;

    /**
     * 收件箱角标：我作为被监督者还没读的「对方回应」数。
     */
    public int unreadCount(Long userId) {
        return eventMapper.countFeedbackUnread(userId);
    }

    /**
     * 不做分页：一个关系里被回应过的事件本来就不多，一次取 50 条足够。
     * 真要做分页，得先按回应时间排序再切页，否则页码会乱。
     */
    public List<FeedbackView> feedback(Long userId, int size) {
        List<Event> events = eventMapper.selectFeedback(userId, size);
        if (events.isEmpty()) {
            return List.of();
        }

        Map<Long, Goal> goals = lookups.goals(events);
        Map<Long, List<Comment>> commentsByEvent = lookups.comments(events);
        Map<Long, SysUser> supervisors = lookups.users(events.stream()
                .map(Event::getSupervisorId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));

        return events.stream()
                .map(event -> {
                    Goal goal = goals.get(event.getGoalId());
                    SysUser supervisor = supervisors.get(event.getSupervisorId());
                    return new FeedbackView(
                            event.getId(),
                            event.getType(),
                            goal == null ? "" : goal.getTitle(),
                            event.getCreatedAt(),
                            event.getConfirmedAt(),
                            event.getCounterpartReadAt(),
                            supervisor == null ? DEFAULT_NICKNAME : supervisor.getNickname(),
                            supervisor == null ? "" : supervisor.getAvatarUrl(),
                            commentsByEvent.getOrDefault(event.getId(), List.of()).stream()
                                    .map(comment -> new CommentView(comment.getId(), comment.getContent(),
                                            comment.getCreatedAt()))
                                    .toList());
                })
                .toList();
    }
}
