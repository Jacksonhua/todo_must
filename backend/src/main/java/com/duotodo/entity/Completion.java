package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 打卡记录。一条目标只能打卡一次。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("completion")
public class Completion {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long goalId;

    /** 打卡心得：只进小程序，**不进微信模板**（超长触发 47003、敏感词触发 45168）。 */
    private String note;

    private LocalDateTime completedAt;
}
