package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.entity.Invitation;
import org.apache.ibatis.annotations.Mapper;

/**
 * 邀请码表。
 */
@Mapper
public interface InvitationMapper extends BaseMapper<Invitation> {
}
