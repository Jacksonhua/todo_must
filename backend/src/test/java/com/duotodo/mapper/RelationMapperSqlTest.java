package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 关系 / 额度 的自定义 SQL。 */
class RelationMapperSqlTest extends AbstractMapperSqlTest {

    @Test
    @DisplayName("插入 + 按有序对取回（含状态枚举映射）")
    void insertAndSelectByPair() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");

        Relation relation = new Relation();
        relation.setSupervisedId(supervisedId);
        relation.setSupervisorId(supervisorId);
        relation.setStatus(RelationStatus.ACTIVE);
        relation.setRemainingCount(3);

        assertThat(relationMapper.insert(relation)).isEqualTo(1);

        Relation loaded = relationMapper.selectByPair(supervisedId, supervisorId);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getStatus()).isEqualTo(RelationStatus.ACTIVE);
        assertThat(loaded.getRemainingCount()).isEqualTo(3);
        assertThat(loaded.getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("额度 +1 / -1；扣到 0 以后再扣不动（条件更新）")
    void quotaIncrementAndConditionalDecrement() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);

        assertThat(relationMapper.incrementQuota(supervisedId, supervisorId)).isEqualTo(1);
        assertThat(relationMapper.incrementQuota(supervisedId, supervisorId)).isEqualTo(1);
        assertThat(relationMapper.selectByPair(supervisedId, supervisorId).getRemainingCount()).isEqualTo(2);

        assertThat(relationMapper.decrementQuota(supervisedId, supervisorId)).isEqualTo(1);
        assertThat(relationMapper.decrementQuota(supervisedId, supervisorId)).isEqualTo(1);
        // 已经 0 了：SQL 里的 remaining_count > 0 要挡住
        assertThat(relationMapper.decrementQuota(supervisedId, supervisorId)).isZero();
        assertThat(relationMapper.selectByPair(supervisedId, supervisorId).getRemainingCount()).isZero();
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
    @DisplayName("解散：状态变成已解散，额度清零")
    void dissolveClearsQuota() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 5);

        assertThat(relationMapper.dissolve(supervisedId, supervisorId, RelationStatus.DISSOLVED)).isEqualTo(1);

        Relation loaded = relationMapper.selectByPair(supervisedId, supervisorId);
        assertThat(loaded.getStatus()).isEqualTo(RelationStatus.DISSOLVED);
        assertThat(loaded.getRemainingCount()).isZero();
    }
}
