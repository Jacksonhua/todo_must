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

    /** 已解散（任一方主动结束）。 */
    DISSOLVED(2),

    /**
     * 已断卡：结算时缺卡且没有豁免，契约终止。
     *
     * <p>和「解散」分开：解散是主动结束，断卡是**契约没守住**的结果。
     * 两者都不删历史，区别在文案和重新邀请的入口。
     */
    BROKEN(3);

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
