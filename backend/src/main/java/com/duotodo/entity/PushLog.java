package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 一次微信订阅消息推送尝试。
 *
 * <p>审计用：事件、模板、结果、错误码、时间。业务逻辑不读它。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("push_log")
public class PushLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long eventId;

    /** 当时用的模板 id；没真正发出去（额度不足 / 没 openid）时为 null。 */
    private String templateId;

    private PushResult result;

    /** 微信错误码，比如 43101 / 47003；成功或跳过时为 null。 */
    private Integer errorCode;

    private LocalDateTime createdAt;
}
