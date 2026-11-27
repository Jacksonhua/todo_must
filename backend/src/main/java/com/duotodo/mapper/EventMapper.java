package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.entity.Event;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 事件表。
 */
@Mapper
public interface EventMapper extends BaseMapper<Event> {

    /**
     * 某条关系里，监督者还没读的事件数（首页红点）。
     */
    long countUnread(@Param("supervisorId") Long supervisorId, @Param("supervisedId") Long supervisedId);

    /**
     * 标记事件已推送到微信。
     */
    int markPushed(@Param("id") Long id);

    /**
     * 原子地确认一个事件：只有**还没确认过**的才认领。
     *
     * <p>{@code AND confirmed_at IS NULL} 是幂等的关键 ——
     * 重复提交不会重复授予额度。
     *
     * @return 抢到确认权返回 1；已被确认过返回 0
     */
    int confirmIfNotConfirmed(@Param("id") Long id, @Param("confirmedAt") java.time.LocalDateTime confirmedAt);

    /**
     * 被监督者的「对方回应」：监督者评论过或确认过的事件，按**最近一次回应**倒序。
     *
     * <p>排序必须让数据库做：按事件创建时间排的话，一条刚被评论的旧事件
     * 会沉在列表底部，用户看不到"刚刚有人回复我"。
     */
    java.util.List<Event> selectFeedback(@Param("supervisedId") Long supervisedId,
                                         @Param("limit") int limit);

    /**
     * 我作为监督者**还没确认**的待处理事件数（收件箱角标）。
     *
     * <p>不含：已确认的；21:00 判未完成、后来被补打卡结案的那条（`goal.completed_at`
     * 非空）；中性的改期记录。
     */
    int countPending(@Param("supervisorId") Long supervisorId,
                     @Param("completedType") int completedType,
                     @Param("notCompletedType") int notCompletedType);

    /**
     * 我作为被监督者**还没读**的「对方回应」数。
     */
    int countFeedbackUnread(@Param("supervisedId") Long supervisedId);

    /**
     * 监督者有了新评论/新确认 → 把被监督者那条"已读"清掉，重新变成未读。
     */
    int resetSupervisedRead(@Param("id") Long id);

    /**
     * 补打卡后，把同一目标下**还没确认**的「未完成」事件标成已读。
     *
     * <p>它已经不需要监督者处理了，但**不自动确认** —— 确认等于授权一次订阅，
     * 必须用户自己点，服务端不能代劳。评论记录照常保留。
     */
    int markMissedReadIfUnconfirmed(@Param("goalId") Long goalId,
                                    @Param("type") int type,
                                    @Param("readAt") java.time.LocalDateTime readAt);
}
