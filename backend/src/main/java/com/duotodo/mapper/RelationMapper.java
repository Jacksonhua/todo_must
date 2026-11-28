package com.duotodo.mapper;

import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 关系表。
 *
 * <p>同一对 (被监督者, 监督者) 可以有几段关系（代次），所以按对查询分两种：
 * <ul>
 *   <li>{@link #selectByPair} —— 只取**进行中**的那一段，没有就 null</li>
 *   <li>{@link #selectLatestByPair} —— 取最新一段，不管状态（解散时要能区分「已解散」和「不存在」）</li>
 * </ul>
 */
@Mapper
public interface RelationMapper {

    /**
     * 插入一条关系。撞上「同一对同一代次」时抛 {@code DuplicateKeyException}。
     *
     * <p>{@code useGeneratedKeys}：插入后 {@code relation.id} 会被回填 ——
     * 目标和事件要靠它挂到代次上。
     */
    int insert(Relation relation);

    /** 当前代次（ACTIVE）；没有就返回 null。 */
    Relation selectByPair(@Param("supervisedId") Long supervisedId,
                          @Param("supervisorId") Long supervisorId,
                          @Param("activeStatus") RelationStatus activeStatus);

    /**
     * 这一对的下一段代次：{@code MAX(generation) + 1}，没有历史就是 1。
     *
     * <p>不是在算计数，只是在取「第几段」；并发下两个请求算出同一个值也没关系 ——
     * 唯一键 {@code (supervised_id, supervisor_id, generation)} 会挡住，后者收到冲突再报「关系已存在」。
     */
    int nextGeneration(@Param("supervisedId") Long supervisedId,
                       @Param("supervisorId") Long supervisorId);

    /** 最新一代，不管状态。 */
    Relation selectLatestByPair(@Param("supervisedId") Long supervisedId,
                                @Param("supervisorId") Long supervisorId);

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
     * 我参与的、指定状态的关系（任一侧）。断卡后首页要能把它们列出来。
     */
    List<Relation> selectByStatusForUser(@Param("userId") Long userId,
                                         @Param("status") RelationStatus status);

    /** 所有进行中的关系 —— 结算任务的入口。 */
    List<Relation> selectAllActive();

    /**
     * 记一次结算：连胜、连续推迟、结算日一起写。
     *
     * <p>{@code AND (last_settled_on IS NULL OR last_settled_on < settledOn)} 是幂等的关键：
     * 同一天跑第二次改不到任何行，返回 0。豁免的「消耗 / 获得 / 刷新」也走这一句 ——
     * 条件成立才有机会改，所以不会重复消耗。
     */
    int recordSettlement(@Param("id") Long id,
                         @Param("streakCount") int streakCount,
                         @Param("consecutivePostpones") int consecutivePostpones,
                         @Param("settledOn") java.time.LocalDate settledOn,
                         @Param("immunityExpiresAt") java.time.LocalDateTime immunityExpiresAt);

    /**
     * 断卡：ACTIVE → BROKEN。
     *
     * <p>条件更新（只从 ACTIVE 转），并发下只有一个人能断成功 ——
     * 返回 0 说明别人已经断了，不要再发第二遍消息。
     */
    int breakRelation(@Param("id") Long id,
                      @Param("brokenStatus") RelationStatus brokenStatus,
                      @Param("activeStatus") RelationStatus activeStatus);

    /**
     * 解散关系：只改状态，**不动额度**（额度是用户自己的微信授权，见 ADR-0006）。
     */
    int dissolve(@Param("supervisedId") Long supervisedId,
                 @Param("supervisorId") Long supervisorId,
                 @Param("dissolvedStatus") RelationStatus dissolvedStatus,
                 @Param("activeStatus") RelationStatus activeStatus);
}
