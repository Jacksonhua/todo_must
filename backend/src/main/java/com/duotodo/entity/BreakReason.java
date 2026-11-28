package com.duotodo.entity;

/**
 * 断卡原因：给收件人看的一句话。
 *
 * <p>断卡是定时任务判的，没人点按钮，所以「为什么」必须写在消息里 ——
 * 否则用户只看到「已断卡」，不知道是自己没做还是对方没确认。
 *
 * <p>文案由**后端**维护：它要进站内消息，将来也可能进微信模板。
 */
public enum BreakReason {

    /** 被监督者当天没完成也没推迟。 */
    SUPERVISED_MISSED("被监督者当天没完成"),

    /** 完成/推迟了，但监督者没在 23:59 前确认。 */
    SUPERVISOR_NOT_CONFIRMED("监督者没在当天确认"),

    /** 连续第 2 天推迟，按缺卡结算。 */
    SECOND_POSTPONE("连续第 2 天推迟");

    private final String text;

    BreakReason(String text) {
        this.text = text;
    }

    public String getText() {
        return text;
    }
}
