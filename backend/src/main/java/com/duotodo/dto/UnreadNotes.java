package com.duotodo.dto;

/**
 * 一条目标上"我还没读的留言数"。
 *
 * @param goalId 目标 id
 * @param unread 未读数
 */
public record UnreadNotes(Long goalId, long unread) {
}
