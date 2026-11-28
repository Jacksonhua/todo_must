package com.duotodo.service;

import com.duotodo.entity.Relation;
import com.duotodo.mapper.RelationMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 每天 00:05 结算「昨天」。
 *
 * <p>这里只负责**扫描和兜异常**：一条关系一个事务（在 {@link SettlementService} 里），
 * 某条炸了记 error 就继续下一条 —— 不能让一个坏数据把整批结算拖停。
 *
 * <p>cron 默认 00:05：23:59 截止，留 5 分钟给「最后一分钟才确认」的请求落库。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StreakSettlementScheduler {

    private final RelationMapper relationMapper;
    private final SettlementService settlementService;
    private final Clock clock;

    @Scheduled(cron = "${app.schedule.streak-settlement-cron}")
    public void settleYesterday() {
        LocalDate yesterday = LocalDate.now(clock).minusDays(1);
        List<Relation> relations = relationMapper.selectAllActive();
        if (relations.isEmpty()) {
            log.debug("没有进行中的关系，跳过结算");
            return;
        }

        int settled = 0;
        for (Relation relation : relations) {
            try {
                if (settlementService.settle(relation, yesterday)) {
                    settled++;
                }
            } catch (RuntimeException ex) {
                // 一条出问题不能拖垮整批
                log.error("结算失败 relationId={} settledOn={}", relation.getId(), yesterday, ex);
            }
        }
        log.info("连胜结算完成 settledOn={} 已结 {} 条关系", yesterday, settled);
    }
}
