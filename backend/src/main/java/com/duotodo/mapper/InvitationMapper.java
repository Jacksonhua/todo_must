package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.entity.Invitation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 邀请码表。
 */
@Mapper
public interface InvitationMapper extends BaseMapper<Invitation> {

    /**
     * 原子地占用一个邀请码。
     *
     * <p>{@code WHERE used_by IS NULL} 是并发保护：返回 1 表示"我抢到了"，
     * 返回 0 表示已经被人接受过。**不能**先查后写。
     */
    int markUsed(@Param("code") String code, @Param("usedBy") Long usedBy);
}
