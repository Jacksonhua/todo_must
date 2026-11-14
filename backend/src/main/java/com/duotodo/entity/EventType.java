package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 事件类型。
 *
 * <p>「完成」与「未完成」是**同一种东西**的两个取值 —— 监督者对它们的反应完全一样
 * （评论、确认、拿额度），所以统一成事件，而不是两套结构。
 *
 * @see RelationStatus 关于 {@code @EnumValue} 的说明
 */
public enum EventType {

    /** 完成。 */
    COMPLETED(1),

    /** 未完成：到期日 21:00 仍未完成。 */
    NOT_COMPLETED(2),

    /** 改期：主人声明当前目标不作数并指定了新日期。 */
    POSTPONED(3);

    @EnumValue
    private final int code;

    EventType(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
