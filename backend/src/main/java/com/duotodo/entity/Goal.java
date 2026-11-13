package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.duotodo.mapper.typehandler.GoalStatusTypeHandler;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 目标链上的一个目标。
 *
 * <p>一个关系下同一时刻只有一条 {@link GoalStatus#ACTIVE} 的目标 —— 链条不可分叉。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("goal")
public class Goal {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 被监督者（目标的归属人）。 */
    private Long supervisedId;

    /** 所属关系。 */
    private Long supervisorId;

    /** 目标内容。DB 层就是 VARCHAR(20)，与微信 thing 字段上限一致。 */
    private String title;

    /** 到期日；当天 21:00 未完成就产生「未完成」事件。 */
    private LocalDate dueDate;

    @TableField(typeHandler = GoalStatusTypeHandler.class)
    private GoalStatus status;

    private LocalDateTime createdAt;

    private LocalDateTime completedAt;
}
