package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.EnumValue;

/**
 * 关系状态。
 *
 * <p>{@code @EnumValue} 是必须的：MyBatis-Plus 的默认枚举 handler 是
 * {@code CompositeEnumTypeHandler}，只有带 {@code @EnumValue}（或实现 {@code IEnum}）的枚举
 * 才走码值映射，否则退回"按枚举名"，对着 TINYINT 列会**静默查错**
 * （MySQL 把 {@code 'ACTIVE'} 转成 0）。
 */
public enum RelationStatus {

    /** 正常。 */
    ACTIVE(1),

    /** 已解散。 */
    DISSOLVED(2);

    @EnumValue
    private final int code;

    RelationStatus(int code) {
        this.code = code;
    }

    public int getCode() {
        return code;
    }

    public static RelationStatus of(int code) {
        for (RelationStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知的关系状态: " + code);
    }
}
