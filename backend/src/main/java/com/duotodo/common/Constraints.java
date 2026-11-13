package com.duotodo.common;

/**
 * 硬性约束常量。
 *
 * <p>这些不是"可调参数"，是**外部系统的硬限制**或**产品规则**，
 * 所以用常量而不是配置 —— 配错了反而是 bug。
 */
public final class Constraints {

    /**
     * 目标标题长度上限。
     *
     * <p>微信订阅消息的 {@code thing} 字段就是 20 字上限，{@code goal.title} 在 DB 层
     * 也直接是 {@code VARCHAR(20)} —— 三处必须一致，否则推送会以 {@code 47003} 失败。
     */
    public static final int MAX_GOAL_TITLE_LENGTH = 20;

    /** 昵称长度上限，与 {@code sys_user.nickname} 的列长一致。 */
    public static final int MAX_NICKNAME_LENGTH = 32;

    private Constraints() {
    }
}
