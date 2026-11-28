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
    COMPLETED(1, "已完成"),

    /** 未完成：到期日 21:00 仍未完成。 */
    NOT_COMPLETED(2, "未完成"),

    /** 改期：主人声明当前目标不作数并指定了新日期。 */
    POSTPONED(3, "已改期"),

    /**
     * 邀请被接受：推给**被监督者**的一条纯告知。
     *
     * <p>没有确认动作 —— 收到的人没有要处理的事，只是知道「对方答应了」。
     */
    INVITATION_ACCEPTED(4, "已接受"),

    /**
     * 豁免被用掉：缺卡结算时自动消耗一张，关系保住了。
     *
     * <p>**只发站内**：不推微信、不扣额度。
     */
    IMMUNITY_USED(5, "已用豁免"),

    /**
     * 断卡：结算时缺卡且没有豁免。双方各一条，站内必发，微信按 break 额度能推就推。
     */
    BROKEN(6, "已断卡");

    @EnumValue
    private final int code;

    /**
     * 微信模板里的状态文案。
     *
     * <p>这条文案由**后端**维护 —— 它要出现在微信推送里，而微信推送是后端发的。
     * （接口响应里的面向用户文案仍然是前端的职责。）
     */
    private final String label;

    EventType(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }
}
