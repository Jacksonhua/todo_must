package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户表。
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {
}
