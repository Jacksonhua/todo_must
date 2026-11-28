package com.duotodo.mapper;

import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 关系表。
 *
 * <p>联合主键，MyBatis-Plus 的 {@code BaseMapper} 不支持，因此用 XML Mapper。
 */
@Mapper
public interface RelationMapper {

    /**
     * 插入一条关系。撞上联合主键时抛 {@code DuplicateKeyException} ——
     * 由调用方翻译成"关系已存在"。
     */
    int insert(Relation relation);

    Relation selectByPair(@Param("supervisedId") Long supervisedId, @Param("supervisorId") Long supervisorId);

    /**
     * 我作为被监督者的关系列表。
     *
     * <p>按当前用户过滤在 SQL 里完成 —— 禁止"先查全量再在内存里过滤"。
     */
    List<Relation> selectBySupervisedId(@Param("supervisedId") Long supervisedId,
                                        @Param("activeStatus") RelationStatus activeStatus);

    /**
     * 我作为监督者的关系列表。
     */
    List<Relation> selectBySupervisorId(@Param("supervisorId") Long supervisorId,
                                        @Param("activeStatus") RelationStatus activeStatus);

    /**
     * 解散关系：状态置为已解散。
     *
     * <p>**不动额度**：额度是用户自己的微信授权，按用户 + 模板记在 {@code user_push_quota}，
     * 不属于某条关系（ADR-0006）。
     */
    int dissolve(@Param("supervisedId") Long supervisedId, @Param("supervisorId") Long supervisorId,
                 @Param("dissolvedStatus") RelationStatus dissolvedStatus);
}
