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
}
