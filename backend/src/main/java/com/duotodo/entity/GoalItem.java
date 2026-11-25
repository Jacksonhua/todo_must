package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 目标下的一项子任务。
 *
 * <p>清单是**可选**的（0~5 项）：不填就是"只有一个标题"，跟以前一样。
 *
 * <p>{@code done} 只影响自己和监督者看到的进度，**不产生事件、不推送、不消耗额度** ——
 * 打卡仍然是针对整条目标的一个动作。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("goal_item")
public class GoalItem {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long goalId;

    /** 内容；≤20 字，与 goal.title 一致。 */
    private String title;

    /** 重要（艾森豪威尔矩阵）。 */
    private Boolean important;

    /** 紧急。 */
    private Boolean urgent;

    /** 每天重复：打卡时复制到明天那条，{@code done} 重置。 */
    private Boolean repeatDaily;

    private Boolean done;

    /** 展示顺序；按插入顺序，不按重要度自动重排。 */
    private Integer sortOrder;

    private LocalDateTime createdAt;
}
