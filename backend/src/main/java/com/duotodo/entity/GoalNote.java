package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 目标下的一条留言。
 *
 * <p>双方都能写，**不产生事件、不推送、不消耗额度** —— 它跟「事件评论 + 确认授权」
 * 是两回事，别混（后者才让额度 +1）。
 *
 * <p>{@code readAt} 标记"对方读过了没"。一条目标只有两个参与者、一条留言只有一个作者，
 * 所以不需要额外的已读表。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("goal_note")
public class GoalNote {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long goalId;

    private Long authorId;

    private String content;

    private LocalDateTime createdAt;

    /** 为空表示未读。 */
    private LocalDateTime readAt;
}
