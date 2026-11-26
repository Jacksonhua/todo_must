package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.entity.Comment;
import com.duotodo.entity.Completion;
import com.duotodo.entity.Event;
import com.duotodo.entity.Goal;
import com.duotodo.entity.SysUser;
import com.duotodo.mapper.CommentMapper;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.GoalMapper;
import com.duotodo.mapper.SysUserMapper;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 给一批事件补上关联行：目标、打卡记录、评论、用户。
 *
 * <p>收件箱和「对方回应」都要用。全部是**一次 in 查询**，禁止逐条 selectById ——
 * 那是 N+1，页面上多几个人就爆了。
 */
@Component
@RequiredArgsConstructor
class EventLookups {

    private final GoalMapper goalMapper;
    private final CompletionMapper completionMapper;
    private final CommentMapper commentMapper;
    private final SysUserMapper sysUserMapper;

    Map<Long, Goal> goals(List<Event> events) {
        Set<Long> ids = idsOf(events, Event::getGoalId);
        if (ids.isEmpty()) {
            return Map.of();
        }
        return goalMapper.selectList(Wrappers.<Goal>lambdaQuery().in(Goal::getId, ids))
                .stream().collect(Collectors.toMap(Goal::getId, Function.identity()));
    }

    Map<Long, Completion> completions(List<Event> events) {
        Set<Long> ids = idsOf(events, Event::getCompletionId);
        if (ids.isEmpty()) {
            return Map.of();
        }
        return completionMapper.selectList(Wrappers.<Completion>lambdaQuery().in(Completion::getId, ids))
                .stream().collect(Collectors.toMap(Completion::getId, Function.identity()));
    }

    Map<Long, List<Comment>> comments(List<Event> events) {
        Set<Long> ids = idsOf(events, Event::getId);
        if (ids.isEmpty()) {
            return Map.of();
        }
        return commentMapper.selectList(Wrappers.<Comment>lambdaQuery()
                        .in(Comment::getEventId, ids)
                        .orderByAsc(Comment::getCreatedAt))
                .stream().collect(Collectors.groupingBy(Comment::getEventId));
    }

    Map<Long, SysUser> supervisedUsers(List<Event> events) {
        return users(idsOf(events, Event::getSupervisedId));
    }

    Map<Long, SysUser> users(Set<Long> ids) {
        Set<Long> present = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (present.isEmpty()) {
            return Map.of();
        }
        return sysUserMapper.selectList(Wrappers.<SysUser>lambdaQuery().in(SysUser::getId, present))
                .stream().collect(Collectors.toMap(SysUser::getId, Function.identity()));
    }

    private <T> Set<Long> idsOf(List<T> rows, Function<T, Long> getter) {
        return rows.stream().map(getter).filter(Objects::nonNull).collect(Collectors.toSet());
    }
}
