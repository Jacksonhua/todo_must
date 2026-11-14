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
}
