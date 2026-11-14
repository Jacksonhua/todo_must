package com.duotodo.dto;

/**
 * 评论 + 确认的结果。
 *
 * @param confirmed      本次调用是否**首次**完成了确认（false = 之前已确认过，额度没有再加）
 * @param remainingCount 我剩余的推送次数
 */
public record InteractionResult(boolean confirmed, Integer remainingCount) {
}
