package com.duotodo.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.binarywang.wx.miniapp.api.WxMaMsgService;
import cn.binarywang.wx.miniapp.api.WxMaService;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.domain.EventRaised;
import com.duotodo.entity.Completion;
import com.duotodo.entity.EventType;
import com.duotodo.entity.GoalStatus;
import com.duotodo.mapper.CompletionMapper;
import com.duotodo.mapper.SysUserMapper;
import com.duotodo.service.GoalExpiryScheduler;
import com.duotodo.service.GoalService;
import com.duotodo.service.InvitationService;
import com.duotodo.service.NotifyService;
import com.duotodo.service.RelationService;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * 集成测试：**打真实的 MySQL**。
 *
 * <p>这些是 mock 测不出来、必须打真库验的部分 —— 唯一键、条件更新、幂等、并发。
 * 跑法：{@code mvn -q verify -Pintegration}
 *
 * <p>需要先建好测试库（见 docs/local-dev.md §1）：
 * {@code CREATE DATABASE duotodo_test ...; GRANT ALL ON duotodo_test.* TO 'duotodo'@'localhost';}
 */
@Tag("integration")
@ActiveProfiles("integration")
@SpringBootTest
class ConcurrencyIntegrationTest {

    private static final int THREADS = 10;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private Clock clock;

    @Autowired
    private SysUserMapper sysUserMapper;

    @Autowired
    private CompletionMapper completionMapper;

    @Autowired
    private InvitationService invitationService;

    @Autowired
    private RelationService relationService;

    @Autowired
    private GoalService goalService;

    @Autowired
    private GoalExpiryScheduler goalExpiryScheduler;

    @Autowired
    private NotifyService notifyService;

    /** 微信 SDK 换成 mock —— 集成测试不碰外网。 */
    @MockBean
    private WxMaService wxMaService;

    @MockBean
    private WxMaMsgService wxMaMsgService;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.update("DELETE FROM event");
        jdbcTemplate.update("DELETE FROM comment");
        jdbcTemplate.update("DELETE FROM completion");
        jdbcTemplate.update("DELETE FROM goal");
        jdbcTemplate.update("DELETE FROM relation");
        jdbcTemplate.update("DELETE FROM invitation");
        jdbcTemplate.update("DELETE FROM sys_user");
        // mock 的 WxMaService 要能给出 msgService，否则 NotifyService 推的时候会 NPE
        org.mockito.Mockito.when(wxMaService.getMsgService()).thenReturn(wxMaMsgService);
    }

    // ---------- 迁移 ----------

    @Test
    @DisplayName("Flyway 把 7 张表都建出来了")
    void schemaIsMigrated() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE()",
                String.class);

        assertThat(tables).contains("sys_user", "invitation", "relation", "goal", "completion", "event", "comment");
    }

    // ---------- 并发：邀请码 ----------

    @Test
    @DisplayName("并发接受同一个邀请码：只有一个人成功")
    void onlyOneSupervisorCanAcceptTheSameInvitation() throws Exception {
        Long supervisedId = createUser("A");
        String code = invitationService.create(supervisedId, "背单词", java.util.List.of(), false, false).code();

        List<Future<Boolean>> futures = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        try {
            for (int i = 0; i < THREADS; i++) {
                Long supervisorId = createUser("supervisor-" + i);
                futures.add(pool.submit(() -> {
                    start.await();
                    try {
                        relationService.accept(supervisorId, code, true, false);
                        return true;
                    } catch (BusinessException ex) {
                        assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVITATION_ALREADY_USED);
                        return false;
                    }
                }));
            }
            start.countDown();

            int successes = 0;
            for (Future<Boolean> future : futures) {
                if (Boolean.TRUE.equals(future.get(30, TimeUnit.SECONDS))) {
                    successes++;
                }
            }

            assertThat(successes).isEqualTo(1);
            assertThat(count("relation")).isEqualTo(1);
            assertThat(count("invitation")).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------- 并发：额度 ----------

    @Test
    @DisplayName("并发扣减额度：只扣到 0，绝不为负")
    void concurrentQuotaDeductionNeverGoesNegative() throws Exception {
        Long supervisedId = createUser("A");
        Long supervisorId = createUser("B");
        relationService.accept(supervisorId, invitationService.create(supervisedId, "背单词", java.util.List.of(), false, false).code(), true, false);
        // 只有 1 次额度
        assertThat(remainingCount(supervisorId)).isEqualTo(1);

        List<Future<Void>> futures = new ArrayList<>();
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        try {
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    notifyService.push(new EventRaised(1L, supervisedId, supervisorId, supervisorId,
                            EventType.COMPLETED, 1L, com.duotodo.common.PushTemplate.DAILY));
                    return null;
                }));
            }
            start.countDown();
            for (Future<Void> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }

            int remaining = remainingCount(supervisorId);
            assertThat(remaining).isEqualTo(0);
            assertThat(remaining).isNotNegative();
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------- 幂等：定时任务 ----------

    @Test
    @DisplayName("到期检查跑两次：每个收件人只产生一条「未完成」事件")
    void expiryJobIsIdempotent() {
        Long supervisedId = createUser("A");
        Long supervisorId = createUser("B");
        relationService.accept(supervisorId, invitationService.create(supervisedId, "背单词", java.util.List.of(), false, false).code(), true, false);
        // accept 顺手建了初始目标，到期日就是今天 —— 正好是被检查的那一条
        Long goalId = jdbcTemplate.queryForObject(
                "SELECT id FROM goal WHERE supervised_id = ? AND supervisor_id = ?",
                Long.class, supervisedId, supervisorId);

        goalExpiryScheduler.markMissedGoals();
        goalExpiryScheduler.markMissedGoals();

        Integer missed = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM event WHERE goal_id = ? AND type = ?",
                Integer.class, goalId, EventType.NOT_COMPLETED.getCode());
        // 监督者一行、被监督者一行；跑两次也不会变成四条
        assertThat(missed).isEqualTo(2);
        Integer receivers = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT receiver_id) FROM event WHERE goal_id = ? AND type = ?",
                Integer.class, goalId, EventType.NOT_COMPLETED.getCode());
        assertThat(receivers).isEqualTo(2);
    }

    // ---------- 唯一约束 ----------

    @Test
    @DisplayName("一条目标只能打卡一次：唯一键兜住")
    void completionUniqueConstraintBlocksDoubleCheckIn() {
        Long supervisedId = createUser("A");
        Long supervisorId = createUser("B");
        relationService.accept(supervisorId, invitationService.create(supervisedId, "背单词", java.util.List.of(), false, false).code(), true, false);
        Long goalId = jdbcTemplate.queryForObject(
                "SELECT id FROM goal WHERE supervised_id = ? AND supervisor_id = ?", Long.class, supervisedId, supervisorId);

        Completion completion = new Completion();
        completion.setGoalId(goalId);
        completion.setNote("第一次");
        completionMapper.insert(completion);

        Completion duplicate = new Completion();
        duplicate.setGoalId(goalId);
        duplicate.setNote("第二次");

        assertThatThrownBy(() -> completionMapper.insert(duplicate)).isInstanceOf(DuplicateKeyException.class);
        assertThat(count("completion")).isEqualTo(1);
    }

    // ---------- 工具 ----------

    private Long createUser(String nickname) {
        com.duotodo.entity.SysUser user = new com.duotodo.entity.SysUser();
        user.setOpenid("openid-" + nickname + "-" + System.nanoTime());
        user.setNickname(nickname);
        user.setAvatarUrl("");
        sysUserMapper.insert(user);
        return user.getId();
    }

    private int count(String table) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private int remainingCount(Long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT remaining_count FROM user_push_quota WHERE user_id = ? AND template_id = 'daily'",
                Integer.class, userId);
    }
}
