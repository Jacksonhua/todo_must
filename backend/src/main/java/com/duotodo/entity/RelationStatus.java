package com.duotodo.entity;

/**
 * 关系状态。
 *
 * <p>数据库里存的是码值，实体里用的是枚举 —— 中间的映射由
 * {@code RelationStatusTypeHandler} 显式完成，不依赖框架的隐式约定。
 */
public enum RelationStatus {

    /** 正常。 */
    ACTIVE(1),

    /** 已解散。 */
    DISSOLVED(2);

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
