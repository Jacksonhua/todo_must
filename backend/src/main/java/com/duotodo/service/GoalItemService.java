package com.duotodo.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.dto.GoalItemRequest;
import com.duotodo.dto.GoalItemView;
import com.duotodo.dto.ItemProgress;
import com.duotodo.entity.Goal;
import com.duotodo.entity.GoalItem;
import com.duotodo.mapper.GoalItemMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 目标下的子任务清单。
 *
 * <p>三条不能破的规则：
 * <ol>
 *   <li>只有**目标的归属人**能改能勾（监督者只读）</li>
 *   <li>勾选只能对**已到期**的目标做（和打卡同一条线，见 T-035）</li>
 *   <li>勾选不产生事件、不推送、不消耗额度 —— 打卡仍然是针对整条目标的一个动作</li>
 * </ol>
 */
@Service
@RequiredArgsConstructor
public class GoalItemService {

    private final GoalItemMapper goalItemMapper;
    private final GoalAccess goalAccess;
    private final Clock clock;

    public List<GoalItemView> list(Long goalId) {
        return goalItemMapper.selectList(Wrappers.<GoalItem>lambdaQuery()
                        .eq(GoalItem::getGoalId, goalId)
                        .orderByAsc(GoalItem::getSortOrder)
                        .orderByAsc(GoalItem::getId))
                .stream()
                .map(GoalItemView::from)
                .toList();
    }

    /**
     * 整体提交清单：按 id 对账 —— 有 id 的改文字和标记（**保留 done**），
     * 没 id 的新增，不在本次提交里的删除。
     *
     * <p>编辑**不受日期限制**：明天那份也能改措辞。只有勾选受日期限制。
     */
    @Transactional(rollbackFor = Exception.class)
    public List<GoalItemView> replace(Long userId, Long goalId, List<GoalItemRequest> items) {
        goalAccess.requireOwnedActive(userId, goalId);

        Map<Long, GoalItem> existing = goalItemMapper.selectList(Wrappers.<GoalItem>lambdaQuery()
                        .eq(GoalItem::getGoalId, goalId))
                .stream()
                .collect(Collectors.toMap(GoalItem::getId, Function.identity()));

        Set<Long> kept = new HashSet<>();
        int order = 0;
        for (GoalItemRequest request : items) {
            String title = request.title().trim();
            if (request.id() != null && existing.containsKey(request.id())) {
                GoalItem patch = new GoalItem();
                patch.setId(request.id());
                patch.setTitle(title);
                patch.setImportant(request.important());
                patch.setUrgent(request.urgent());
                patch.setRepeatDaily(request.repeatDaily());
                patch.setSortOrder(order++);
                goalItemMapper.updateById(patch);
                kept.add(request.id());
            } else {
                GoalItem created = newItem(goalId, title, request.important(), request.urgent(),
                        request.repeatDaily(), order++);
                goalItemMapper.insert(created);
                kept.add(created.getId());
            }
        }

        List<Long> removed = existing.keySet().stream().filter(id -> !kept.contains(id)).toList();
        if (!removed.isEmpty()) {
            goalItemMapper.deleteBatchIds(removed);
        }
        return list(goalId);
    }

    /**
     * 勾选一项。**单向**：勾上之后不能取消。
     *
     * <p>「做完了」是既成事实，不是可以来回拨的开关 —— 能取消的话，清单进度
     * 和打卡记录就对不上了。所以这里：
     * <ul>
     *   <li>只往库里写 {@code true}，**从不写 false** —— 并发下也不会把已勾的改回去</li>
     *   <li>已勾的再勾一次是幂等成功（双击、重放都不会报错）</li>
     *   <li>已勾的想取消 → {@link ErrorCode#GOAL_ITEM_ALREADY_DONE}</li>
     *   <li>还没勾的发「取消」是空操作，不写库</li>
     * </ul>
     *
     * <p>到期日还没到就拒绝（{@link ErrorCode#GOAL_NOT_DUE_YET}）——
     * 今天声明明天做完了，是自相矛盾的声明。
     */
    @Transactional(rollbackFor = Exception.class)
    public GoalItemView setDone(Long userId, Long goalId, Long itemId, boolean done) {
        Goal goal = goalAccess.requireOwnedActive(userId, goalId);
        if (goal.getDueDate() != null && goal.getDueDate().isAfter(LocalDate.now(clock))) {
            throw new BusinessException(ErrorCode.GOAL_NOT_DUE_YET);
        }

        GoalItem item = goalItemMapper.selectById(itemId);
        if (item == null || !goalId.equals(item.getGoalId())) {
            throw new BusinessException(ErrorCode.GOAL_ITEM_NOT_FOUND);
        }

        boolean alreadyDone = Boolean.TRUE.equals(item.getDone());
        if (!done) {
            if (alreadyDone) {
                throw new BusinessException(ErrorCode.GOAL_ITEM_ALREADY_DONE);
            }
            return GoalItemView.from(item);
        }
        if (alreadyDone) {
            return GoalItemView.from(item);
        }

        GoalItem patch = new GoalItem();
        patch.setId(itemId);
        patch.setDone(true);
        goalItemMapper.updateById(patch);

        item.setDone(true);
        return GoalItemView.from(item);
    }

    /**
     * 打卡接上明天：只复制「每天重复」的项，勾选状态重置。
     */
    public void copyRepeating(Long fromGoalId, Long toGoalId) {
        copy(fromGoalId, toGoalId, true);
    }

    /**
     * 改期：整份复制。改期是"同一件事往后挪"，不是"换一天的新计划"，
     * 所以连一次性的项也带过去，勾选状态重置。
     */
    public void copyAll(Long fromGoalId, Long toGoalId) {
        copy(fromGoalId, toGoalId, false);
    }

    /**
     * 把邀请时填的清单展开成第一条目标的子任务（{@code done} 一律未勾）。
     */
    public void createAll(Long goalId, List<GoalItemRequest> items) {
        int order = 0;
        for (GoalItemRequest request : items) {
            goalItemMapper.insert(newItem(goalId, request.title().trim(), request.important(),
                    request.urgent(), request.repeatDaily(), order++));
        }
    }

    /**
     * 批量取进度，首页卡片上的「2/5」。
     */
    public Map<Long, ItemProgress> progress(Collection<Long> goalIds) {
        if (goalIds == null || goalIds.isEmpty()) {
            return Map.of();
        }
        return goalItemMapper.progressByGoalIds(goalIds).stream()
                .collect(Collectors.toMap(ItemProgress::goalId, Function.identity()));
    }

    private void copy(Long fromGoalId, Long toGoalId, boolean onlyRepeating) {
        List<GoalItem> source = goalItemMapper.selectList(Wrappers.<GoalItem>lambdaQuery()
                .eq(GoalItem::getGoalId, fromGoalId)
                .orderByAsc(GoalItem::getSortOrder)
                .orderByAsc(GoalItem::getId));

        List<GoalItem> copies = new ArrayList<>();
        int order = 0;
        for (GoalItem item : source) {
            if (onlyRepeating && !Boolean.TRUE.equals(item.getRepeatDaily())) {
                continue;
            }
            copies.add(newItem(toGoalId, item.getTitle(),
                    Boolean.TRUE.equals(item.getImportant()),
                    Boolean.TRUE.equals(item.getUrgent()),
                    Boolean.TRUE.equals(item.getRepeatDaily()),
                    order++));
        }
        copies.forEach(goalItemMapper::insert);
    }

    private GoalItem newItem(Long goalId, String title, boolean important, boolean urgent,
                             boolean repeatDaily, int order) {
        GoalItem item = new GoalItem();
        item.setGoalId(goalId);
        item.setTitle(title);
        item.setImportant(important);
        item.setUrgent(urgent);
        item.setRepeatDaily(repeatDaily);
        // 新的一律未勾：昨天做完的项今天还没做，这是事实
        item.setDone(false);
        item.setSortOrder(order);
        return item;
    }
}
