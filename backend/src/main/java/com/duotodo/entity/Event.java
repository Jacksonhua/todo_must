package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 事件：一次「完成」或一次「未完成」（或一次「改期」）。
 *
 * <p>这张表同时兼任站内通知 —— {@code pushed = 0} 表示没推出去，只留在站内。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("event")
public class Event {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 事件主体：被监督者。 */
    private Long supervisedId;

    /** 事件接收者：监督者。 */
    private Long supervisorId;

    private EventType type;

    private Long goalId;

    private Long completionId;

    /** 是否已推送到微信；false 表示只留在站内。 */
    private Boolean pushed;

    /** 为空表示未读（首页红点）。 */
    private LocalDateTime readAt;

    /**
     * 被监督者的已读时间。
     *
     * <p>和监督者的 {@code readAt} 分开：监督者评论/确认后这一列被重置为 null，
     * 被监督者那边就多一条"对方回应"的未读。
     */
    private LocalDateTime supervisedReadAt;

    /** 监督者确认的时刻；为空表示还没确认。 */
    private LocalDateTime confirmedAt;

    private LocalDateTime createdAt;
}
