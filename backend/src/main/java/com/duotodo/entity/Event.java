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

    /** 所属关系代次。 */
    private Long relationId;

    /** 事件主体：被监督者。 */
    private Long supervisedId;

    /** 事件接收者：监督者。 */
    private Long supervisorId;

    /** 这条事件的收件人 —— 可以是监督者，也可以是被监督者自己（21:00 提醒）。 */
    private Long receiverId;

    private EventType type;

    /** 一句话说明，只给纯告知类事件用（比如断卡原因）；普通事件为 null。 */
    private String reason;

    private Long goalId;

    private Long completionId;

    /** 是否已推送到微信；false 表示只留在站内。 */
    private Boolean pushed;

    /** 为空表示未读（首页红点）。 */
    private LocalDateTime readAt;

    /**
     * **非收件人**的已读时间。
     *
     * <p>收件人的已读是 {@code readAt}；这一列记的是「没收到这条、但和它有关的那个人」看过没 ——
     * 也就是被监督者看「对方回应」的口径。监督者评论/确认后这一列被重置为 null，
     * 被监督者那边就多一条未读。
     */
    private LocalDateTime counterpartReadAt;

    /** 监督者确认的时刻；为空表示还没确认。 */
    private LocalDateTime confirmedAt;

    private LocalDateTime createdAt;
}
