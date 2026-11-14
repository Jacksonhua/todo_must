package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 评论（流水，不覆盖 —— 同一条事件下可以留多条）。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("comment")
public class Comment {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long eventId;

    /** 评论者 = 监督者。 */
    private Long supervisorId;

    private String content;

    private LocalDateTime createdAt;
}
