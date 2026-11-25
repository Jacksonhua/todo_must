package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.dto.GoalNoteView;
import com.duotodo.dto.UnreadNotes;
import com.duotodo.entity.GoalNote;
import com.duotodo.mapper.GoalNoteMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 目标下的留言流：**双方都能写**。
 *
 * <p>硬约束（有测试钉着）：留言**不产生事件、不改 {@code event.confirmed_at}、
 * 不消耗也不增加额度、不推送**。它跟「事件评论 + 确认授权」是两件不同的事 ——
 * 后者才让额度 +1。
 */
@Service
@RequiredArgsConstructor
public class GoalNoteService {

    private final GoalNoteMapper goalNoteMapper;
    private final GoalAccess goalAccess;
    private final Clock clock;

    /**
     * 这条目标的留言流，按时间正序。段内双方都能看。
     */
    public List<GoalNoteView> list(Long userId, Long goalId) {
        goalAccess.requireMember(userId, goalId);
        return goalNoteMapper.selectList(Wrappers.<GoalNote>lambdaQuery()
                        .eq(GoalNote::getGoalId, goalId)
                        .orderByAsc(GoalNote::getCreatedAt)
                        .orderByAsc(GoalNote::getId))
                .stream()
                .map(note -> GoalNoteView.of(note, userId))
                .toList();
    }

    /**
     * 写一条。段内双方都能写。
     *
     * <p>注意：这里**不碰** event / relation 表 —— 留言没有业务后果。
     */
    @Transactional(rollbackFor = Exception.class)
    public GoalNoteView create(Long userId, Long goalId, String content) {
        goalAccess.requireMember(userId, goalId);

        GoalNote note = new GoalNote();
        note.setGoalId(goalId);
        note.setAuthorId(userId);
        note.setContent(content.trim());
        note.setCreatedAt(LocalDateTime.now(clock));
        goalNoteMapper.insert(note);

        return GoalNoteView.of(note, userId);
    }

    /**
     * 打卡时写的那句心得，也落一条到流里。
     *
     * <p>作者是被监督者；调用方保证已经在同一个事务里（打卡事务）。
     *
     * <p>为什么 {@code completion.note} 也照写：事件详情和关系时间线读的是那一列，
     * 有测试覆盖。这里只多一条流里的记录，**唯一写入方是打卡事务**，不会出现两个真相。
     */
    public void appendCheckinNote(Long goalId, Long authorId, String content) {
        if (content == null || content.isBlank()) {
            return;
        }
        GoalNote note = new GoalNote();
        note.setGoalId(goalId);
        note.setAuthorId(authorId);
        note.setContent(content.trim());
        note.setCreatedAt(LocalDateTime.now(clock));
        goalNoteMapper.insert(note);
    }

    /**
     * 打开详情页时，把"别人写给我、还没读"的留言标成已读。
     */
    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long userId, Long goalId) {
        goalAccess.requireMember(userId, goalId);
        goalNoteMapper.markRead(goalId, userId, LocalDateTime.now(clock));
    }

    /**
     * 批量未读数，首页卡片上的小数字。
     */
    public Map<Long, Long> unreadCounts(Collection<Long> goalIds, Long viewerId) {
        if (goalIds == null || goalIds.isEmpty()) {
            return Map.of();
        }
        return goalNoteMapper.countUnreadByGoalIds(goalIds, viewerId).stream()
                .collect(Collectors.toMap(UnreadNotes::goalId, UnreadNotes::unread,
                        (a, b) -> a, java.util.LinkedHashMap::new));
    }
}
