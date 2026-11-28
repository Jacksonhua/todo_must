package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 关系的自定义 SQL。额度已改到 {@link UserPushQuotaMapper}，不在这里。 */
class RelationMapperSqlTest extends AbstractMapperSqlTest {

    @Test
    @DisplayName("插入 + 按有序对取回（含状态与代次映射）")
    void insertAndSelectByPair() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");

        Relation relation = newRelation(supervisedId, supervisorId);
        assertThat(relationMapper.insert(relation)).isEqualTo(1);
        // useGeneratedKeys 要回填 id —— 目标和事件靠它挂代次
        assertThat(relation.getId()).isNotNull();

        Relation loaded = relationMapper.selectByPair(supervisedId, supervisorId, RelationStatus.ACTIVE);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getId()).isEqualTo(relation.getId());
        assertThat(loaded.getStatus()).isEqualTo(RelationStatus.ACTIVE);
        assertThat(loaded.getGeneration()).isEqualTo(1);
        assertThat(loaded.getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("同一对两代共存：selectByPair 只返回 ACTIVE，selectLatest 取最新的")
    void twoGenerationsCoexist() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");

        Relation first = newRelation(supervisedId, supervisorId);
        relationMapper.insert(first);
        // 第一代断掉
        relationMapper.dissolve(supervisedId, supervisorId, RelationStatus.DISSOLVED,
                RelationStatus.ACTIVE);

        Relation second = newRelation(supervisedId, supervisorId);
        second.setGeneration(2);
        relationMapper.insert(second);

        assertThat(relationMapper.selectByPair(supervisedId, supervisorId, RelationStatus.ACTIVE).getId())
                .isEqualTo(second.getId());
        assertThat(relationMapper.selectLatestByPair(supervisedId, supervisorId).getId())
                .isEqualTo(second.getId());
        // 两行都在，历史没被覆盖
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM `relation` WHERE `supervised_id` = ? AND `supervisor_id` = ?",
                Integer.class, supervisedId, supervisorId)).isEqualTo(2);
    }

    @Test
    @DisplayName("按被监督者 / 监督者查，只返回进行中的关系")
    void selectByRoleFiltersStatus() {
        long a = user("小A");
        long b = user("小B");
        long c = user("小C");

        relation(a, b, 1);
        relation(a, c, 1);
        // 把其中一条解散
        jdbc.update("UPDATE `relation` SET `status` = 2 WHERE `supervised_id` = ? AND `supervisor_id` = ?", a, c);

        assertThat(relationMapper.selectBySupervisedId(a, RelationStatus.ACTIVE))
                .extracting(Relation::getSupervisorId)
                .containsExactly(b);
        assertThat(relationMapper.selectBySupervisorId(b, RelationStatus.ACTIVE))
                .extracting(Relation::getSupervisedId)
                .containsExactly(a);
        assertThat(relationMapper.selectBySupervisorId(c, RelationStatus.ACTIVE)).isEmpty();
    }

    @Test
    @DisplayName("解散：只改状态，不动额度（额度是用户自己的，不属于关系）")
    void dissolveKeepsQuota() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 5);

        assertThat(relationMapper.dissolve(supervisedId, supervisorId, RelationStatus.DISSOLVED,
                RelationStatus.ACTIVE)).isEqualTo(1);

        // 解散后 selectByPair（只查 ACTIVE）返回空，最新一代仍是那一行
        assertThat(relationMapper.selectByPair(supervisedId, supervisorId, RelationStatus.ACTIVE)).isNull();
        Relation loaded = relationMapper.selectLatestByPair(supervisedId, supervisorId);
        assertThat(loaded.getStatus()).isEqualTo(RelationStatus.DISSOLVED);
    }

    @Test
    @DisplayName("结算：写一次成功，同一天再写改不到行（幂等）")
    void recordSettlementIsIdempotent() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        long relationId = relation(supervisedId, supervisorId, 0);
        LocalDate day = LocalDate.of(2026, 11, 14);

        assertThat(relationMapper.recordSettlement(relationId, 3, 0, day, null)).isEqualTo(1);
        // 同一天再跑一次：条件更新打不中，返回 0
        assertThat(relationMapper.recordSettlement(relationId, 9, 9, day, null)).isZero();

        Relation loaded = relationMapper.selectLatestByPair(supervisedId, supervisorId);
        assertThat(loaded.getStreakCount()).isEqualTo(3);
        assertThat(loaded.getConsecutivePostpones()).isZero();
        assertThat(loaded.getLastSettledOn()).isEqualTo(day);
    }

    private Relation newRelation(long supervisedId, long supervisorId) {
        Relation relation = new Relation();
        relation.setSupervisedId(supervisedId);
        relation.setSupervisorId(supervisorId);
        relation.setGeneration(1);
        relation.setStatus(RelationStatus.ACTIVE);
        relation.setStreakCount(0);
        relation.setConsecutivePostpones(0);
        return relation;
    }
}
