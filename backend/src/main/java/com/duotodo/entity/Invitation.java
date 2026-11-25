package com.duotodo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 邀请码。接受后生成一条 {@code relation} 与一条初始目标。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
@TableName("invitation")
public class Invitation {

    /** 主键就是邀请码本身（不可预测的字符串，不是自增 id）。 */
    @TableId(type = IdType.INPUT)
    private String code;

    /** 被监督者 = 邀请发起人。 */
    private Long supervisedId;

    /** 被监督者的第一个目标，接受时创建。 */
    private String goalTitle;

    /**
     * 邀请时填的子任务清单（JSON 数组），接受时展开成 {@code goal_item}。
     *
     * <p>只做中转，不在接口里返回 —— 接受页不展示清单。
     */
    private String itemsJson;

    private LocalDateTime expiresAt;

    /** 接受者 = 监督者；为空表示还没人接受。 */
    private Long usedBy;

    private LocalDateTime usedAt;

    private LocalDateTime createdAt;
}
