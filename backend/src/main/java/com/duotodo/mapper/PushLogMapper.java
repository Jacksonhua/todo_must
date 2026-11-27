package com.duotodo.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.duotodo.entity.PushLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 推送审计日志。只写不读（业务不依赖它）。
 */
@Mapper
public interface PushLogMapper extends BaseMapper<PushLog> {
}
