package com.duotodo.mapper;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 打卡记录表。
 */
@Mapper
public interface CompletionMapper {

    /**
     * 某条关系里，被监督者最后一次打卡的时刻。没有打卡记录时返回 {@code null}。
     */
    LocalDateTime selectLastCompletedAt(@Param("supervisedId") Long supervisedId,
                                        @Param("supervisorId") Long supervisorId);
}
