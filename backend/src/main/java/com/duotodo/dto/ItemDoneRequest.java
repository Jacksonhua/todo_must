package com.duotodo.dto;

/**
 * 勾选 / 取消勾选一项子任务。
 *
 * @param done 目标状态（不是"切换"，避免重复提交把状态翻来翻去）
 */
public record ItemDoneRequest(boolean done) {
}
