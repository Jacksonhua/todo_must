package com.duotodo.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 关系：被监督者 → 监督者的一段契约。
 *
 * <p>同一对 (被监督者, 监督者) 可以有几段关系：断卡后重新接受邀请就是**新的一代**。
 * 唯一键是 {@code (supervised_id, supervisor_id, generation)}，同时只有一条 {@code ACTIVE}。
 *
 * <p>为什么主键是自增 {@code id} 而不是 (supervised_id, supervisor_id)：
 * 复合主键装不下第二段关系，而目标/事件必须能指向「属于哪一段」。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
public class Relation {

    private Long id;

    /** 被监督者（活是我干的）。 */
    private Long supervisedId;

    /** 监督者（负责确认和收通知）。 */
    private Long supervisorId;

    /** 第几段关系，从 1 开始。 */
    private Integer generation;

    private RelationStatus status;

    /** 已退役：额度改成按用户 + 模板记，这一列只为兼容旧代码保留，T-066 会删。 */
    private Integer remainingCount;

    /** 连胜天数：履约成功 +1，缺卡（无豁免）归零。 */
    private Integer streakCount;

    /** 连续推迟次数：正常完成或豁免覆盖时归零。 */
    private Integer consecutivePostpones;

    /** 豁免到期时间；null = 没有豁免。 */
    private LocalDateTime immunityExpiresAt;

    /** 最后结算到哪一天 —— 结算任务的幂等标记。 */
    private LocalDate lastSettledOn;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
