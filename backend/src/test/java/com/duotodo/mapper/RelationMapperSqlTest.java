package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 关系的自定义 SQL。额度已改到 {@link UserPushQuotaMapper}，不在这里。 */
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
        // 旧列已退役，仍然是 NOT NULL，跟着写 0
        relation.setRemainingCount(0);

        assertThat(relationMapper.insert(relation)).isEqualTo(1);

        Relation loaded = relationMapper.selectByPair(supervisedId, supervisorId);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getStatus()).isEqualTo(RelationStatus.ACTIVE);
        assertThat(loaded.getCreatedAt()).isNotNull();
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

        assertThat(relationMapper.dissolve(supervisedId, supervisorId, RelationStatus.DISSOLVED)).isEqualTo(1);

        Relation loaded = relationMapper.selectByPair(supervisedId, supervisorId);
        assertThat(loaded.getStatus()).isEqualTo(RelationStatus.DISSOLVED);
        // 旧列不该被这次的 SQL 碰 —— 它已经不参与任何业务
        assertThat(loaded.getRemainingCount()).isEqualTo(5);
    }
}
