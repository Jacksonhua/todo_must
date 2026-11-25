package com.duotodo.dto;

/**
 * 一条目标的清单进度。
 *
 * <p>首页卡片只显示「2/5」，不拉整个清单。
 *
 * @param goalId 目标 id
 * @param total  清单项数
 * @param done   已完成项数
 */
public record ItemProgress(Long goalId, int total, int done) {
}
