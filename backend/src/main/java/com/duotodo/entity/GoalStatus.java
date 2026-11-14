package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 目标状态。
 *
 * @see RelationStatus 关于 {@code @EnumValue} 的说明
 */
public enum GoalStatus {

    /** 进行中。 */
    ACTIVE(0),

    /** 已完成。 */
    COMPLETED(1),

    /** 已改期终止 —— 改期会终止旧目标并接上新的。 */
    POSTPONED(2),

    /** 关系解散导致终止。 */
    TERMINATED(3);

    @EnumValue
    private final int code;

    GoalStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public static GoalStatus of(int code) {
        for (GoalStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知的目标状态: " + code);
    }
}
