package com.duotodo.entity;

import java.time.LocalDateTime;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

/**
 * 关系（有向对）：被监督者 ↔ 监督者。
 *
 * <p>联合主键 {@code (supervised_id, supervisor_id)} —— 同一对人只能有一段关系。
 * MyBatis-Plus 的 {@code BaseMapper} 不支持复合主键，所以这张表用 XML Mapper。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = false)
public class Relation {

    /** 被监督者（链的归属人）。 */
    private Long supervisedId;

    /** 监督者（持额度、收通知）。 */
    private Long supervisorId;

    private RelationStatus status;

    /** 监督者剩余的推送次数。 */
    private Integer remainingCount;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
