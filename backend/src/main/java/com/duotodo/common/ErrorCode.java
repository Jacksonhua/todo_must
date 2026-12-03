package com.duotodo.common;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 业务错误码。分段与 HTTP status 对齐，规则：HTTP status = {@code code / 100}（整除）。
 *
 * <p>新增错误码从所属段的末尾往后排，**不复用已废弃的号**。
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // 400 参数 / 请求格式错误
    PARAM_MISSING(40001, "参数缺失"),
    PARAM_TOO_LONG(40002, "参数超长"),
    PARAM_INVALID(40003, "参数不合法"),

    // 401 未认证
    TOKEN_INVALID(40101, "登录状态已失效，请重新进入"),

    // 403 无权限
    FORBIDDEN(40300, "无权限"),
    NOT_RELATION_MEMBER(40301, "你不是这条关系的成员"),
    NOT_GOAL_OWNER(40302, "只有目标的归属人才能定目标"),

    // 404 资源不存在
    RELATION_NOT_FOUND(40401, "关系不存在"),
    GOAL_NOT_FOUND(40402, "目标不存在"),
    EVENT_NOT_FOUND(40403, "事件不存在"),
    INVITATION_NOT_FOUND(40404, "邀请码不存在"),
    USER_NOT_FOUND(40405, "用户不存在"),

    /** 清单项不存在，或者不属于这条目标（防越权：不能拿别人 goal 的 itemId）。 */
    GOAL_ITEM_NOT_FOUND(40406, "清单项不存在"),

    /** 静态资源不存在（头像被删了之类）。不能当成 500。 */
    RESOURCE_NOT_FOUND(40400, "资源不存在"),

    // 409 状态冲突
    GOAL_ALREADY_COMPLETED(40901, "该目标已完成，不能重复打卡"),
    INVITATION_ALREADY_USED(40902, "邀请码已被使用"),
    RELATION_DISSOLVED(40903, "关系已解散"),
    GOAL_ALREADY_EXISTS(40904, "已有进行中的目标"),
    INVITATION_EXPIRED(40905, "邀请码已过期"),

    /**
     * 子任务勾上之后不能取消。
     *
     * <p>「做完了」是既成事实，不是可以来回拨的开关；允许取消等于允许把
     * 打卡记录改回去，清单进度也就不可信了。
     */
    GOAL_ITEM_ALREADY_DONE(40906, "这一项已经完成，不能取消"),

    /**
     * 邀请码本人用过，但那段关系已经断卡或解散。
     *
     * <p>不是「码被占了」，而是「这段关系结束了」—— 需要被监督者重新生成邀请，
     * 旧邀请里带的还是当时那天的目标。
     */
    INVITATION_RELATION_ENDED(40907, "邀请码已使用，这段关系已经结束，请让对方重新邀请"),

    // 422 业务规则不允许
    NEXT_GOAL_REQUIRED(42201, "打卡必须填写下一个目标"),
    GOAL_TITLE_EMPTY(42202, "目标标题不能为空"),
    DUE_DATE_IN_PAST(42203, "不能改期到过去的日期"),
    CANNOT_SUPERVISE_SELF(42204, "不能自己监督自己"),
    RELATION_ALREADY_EXISTS(42205, "你们之间的关系已存在"),

    // 429 限流
    RATE_LIMITED(42901, "操作过于频繁，请稍后再试"),

    // 500 内部错误
    INTERNAL_ERROR(50000, "服务器内部错误"),

    // 503 外部依赖失败
    WECHAT_API_ERROR(50301, "微信接口调用失败"),
    QUOTA_DEDUCT_FAILED(50302, "额度扣减失败"),

    /** 头像对象存储没配置好或调用失败。 */
    AVATAR_STORAGE_UNAVAILABLE(50303, "头像存储服务不可用"),

    // 422 头像相关（放在 422 段：都是"请求内容不合法"）
    AVATAR_EMPTY(42206, "头像文件是空的"),
    AVATAR_TOO_LARGE(42207, "头像太大了"),
    AVATAR_TYPE_NOT_ALLOWED(42208, "只支持 png/jpg/gif/webp"),
    AVATAR_PATH_INVALID(42209, "头像路径不合法"),
    AVATAR_STORE_FAILED(42210, "头像保存失败"),

    /**
     * 还没到这一天就打卡。
     *
     * <p>今天打完卡之后，当前目标就是**明天**那一条。如果不拦，
     * 用户可以在同一天里连续打卡，把目标链一路顶到后天、大后天 ——
     * 「每天一个目标」这件事就没了。
     */
    GOAL_NOT_DUE_YET(42211, "还没到这一天"),

    /**
     * 改期只允许「今天 → 明天」。
     *
     * <p>日期由服务端算：让用户选日期等于把「什么时候算违约」交给违约方决定，
     * 而且对已过期的目标，「原到期日 + 1」可能还是今天。
     */
    POSTPONE_ONLY_NEXT_DAY(42212, "改期只能延后一天");

    private final int code;
    private final String defaultMessage;

    /**
     * 该错误码对应的 HTTP status。
     */
    public int httpStatus() {
        return code / 100;
    }
}
