package com.duotodo.dto;

import java.time.LocalDateTime;

/**
 * 一条评论。
 *
 * @param id        评论 id
 * @param content   评论内容
 * @param createdAt 评论时间
 */
public record CommentView(Long id, String content, LocalDateTime createdAt) {
}
