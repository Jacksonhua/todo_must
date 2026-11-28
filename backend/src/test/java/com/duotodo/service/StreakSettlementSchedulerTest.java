package com.duotodo.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.duotodo.entity.Relation;
import com.duotodo.entity.RelationStatus;
import com.duotodo.mapper.RelationMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 定时任务只负责「扫 + 兜异常」，判定逻辑在 {@link SettlementService}。
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StreakSettlementSchedulerTest {

    private static final LocalDate YESTERDAY = LocalDate.of(2026, 11, 14);

    @Mock
    private RelationMapper relationMapper;

    @Mock
    private SettlementService settlementService;

    private StreakSettlementScheduler scheduler;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(
                LocalDateTime.of(2026, 11, 15, 0, 5).toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        scheduler = new StreakSettlementScheduler(relationMapper, settlementService, clock);
    }

    @Test
    @DisplayName("扫所有 ACTIVE 关系，逐条交给结算服务")
    void settlesEveryActiveRelation() {
        Relation first = relation(1L);
        Relation second = relation(2L);
        when(relationMapper.selectAllActive()).thenReturn(List.of(first, second));

        scheduler.settleYesterday();

        verify(settlementService).settle(first, YESTERDAY);
        verify(settlementService).settle(second, YESTERDAY);
    }

    @Test
    @DisplayName("一条关系抛异常，下一条照常结算")
    void oneFailureDoesNotStopTheBatch() {
        Relation first = relation(1L);
        Relation second = relation(2L);
        when(relationMapper.selectAllActive()).thenReturn(List.of(first, second));
        when(settlementService.settle(eq(first), any())).thenThrow(new IllegalStateException("boom"));

        scheduler.settleYesterday();

        verify(settlementService).settle(second, YESTERDAY);
    }

    @Test
    @DisplayName("没有进行中的关系：什么都不做")
    void noActiveRelations() {
        when(relationMapper.selectAllActive()).thenReturn(List.of());

        scheduler.settleYesterday();

        verify(settlementService, org.mockito.Mockito.never()).settle(any(), any());
    }

    private Relation relation(Long id) {
        Relation relation = new Relation();
        relation.setId(id);
        relation.setStatus(RelationStatus.ACTIVE);
        return relation;
    }
}
