package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.entity.Event;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 事件表。
 *
 * <p>每条事件有**唯一收件人**（{@code receiver_id}）：收件箱、已读、角标都按它过滤。
 * 同一个事实可以有两行 —— 21:00 的「未完成」给监督者一行、给被监督者一行。
 *
 * <p>「非收件人」的已读是另一列（{@code counterpart_read_at}），只用于「对方回应」。
 */
@Mapper
public interface EventMapper extends BaseMapper<Event> {

    /**
     * 某个关系里，收件人是我、还没读过的事件数（首页红点）。
     */
    long countUnread(@Param("receiverId") Long receiverId, @Param("supervisedId") Long supervisedId);

    /**
     * 标记事件已推送到微信。
     */
    int markPushed(@Param("id") Long id);

    /**
     * 原子地确认一个事件：只有**还没确认过**的才更新。
     *
     * <p>{@code AND confirmed_at IS NULL} 是幂等的关键 —— 重复提交不会重复加额度。
     * 再带上 {@code receiver_id}：被监督者那条提醒不是「待确认」的东西，
     * 就算有人绕过 Service 直接调，也确认不了。
     *
     * @return 拿到确认权返回 1；已被确认过返回 0
     */
    int confirmIfNotConfirmed(@Param("id") Long id,
                              @Param("confirmedAt") LocalDateTime confirmedAt,
                              @Param("receiverId") Long receiverId);

    /**
     * 被监督者的「对方回应」：监督者评论过或确认过的事件，按**最后一次回应**倒序。
     *
     * <p>不做分页是因为数据量本来就小；排序用回应时间而不是事件时间 ——
     * 否则一条旧事件被评论会顶不到前面。
     */
    List<Event> selectFeedback(@Param("supervisedId") Long supervisedId, @Param("limit") int limit);

    /**
     * 我**还没确认**的待处理事件数（收件箱角标）。
     *
     * <p>口径是 {@code receiver_id = 我 AND supervisor_id = 我}：排除被监督者自己那条提醒 ——
     * 那是「消息」，不是「等我处理」。
     *
     * <p>21:00 的「未完成」如果在 21 点后被打卡结案（{@code goal.completed_at} 非空），
     * 就不算待处理。
     */
    int countPending(@Param("userId") Long userId,
                     @Param("completedType") int completedType,
                     @Param("notCompletedType") int notCompletedType,
                     @Param("postponedType") int postponedType);

    /**
     * 这条目标的某类事件，发给某个收件人的那条，是什么时候被确认的。
     *
     * <p>结算判定用：监督者 23:59 前确认了才算履约。
     */
    LocalDateTime selectConfirmedAt(@Param("goalId") Long goalId,
                                    @Param("type") int type,
                                    @Param("receiverId") Long receiverId);

    /**
     * 我作为被监督者**还没读**的「对方回应」数。
     */
    int countFeedbackUnread(@Param("supervisedId") Long supervisedId);

    /**
     * 监督者有新评论 / 新确认 → 把被监督者那边的「已读」重置，重新变成未读。
     */
    int resetCounterpartRead(@Param("id") Long id);

    /**
     * 被打卡后，把同一目标下**还没确认**的「未完成」事件标成已读。
     *
     * <p>事件已经不需要监督者处理了，但**不自动确认** —— 确认等于授权一次订阅，
     * 只能由用户自己点。
     */
    int markMissedReadIfUnconfirmed(@Param("goalId") Long goalId,
                                    @Param("type") int type,
                                    @Param("readAt") LocalDateTime readAt);
}
