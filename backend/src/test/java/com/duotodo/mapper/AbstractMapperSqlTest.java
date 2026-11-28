package com.duotodo.mapper;

import java.sql.Date;
import java.sql.Timestamp;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Mapper SQL 测试的公共底座：**内存 H2（MySQL 模式）**。
 *
 * <p>为什么不用真 MySQL：单元测试不该依赖外部服务，CI 上也起不来。
 * 这里验的是"SQL 写得对不对、列名对不对、结果映射得对不对"——
 * 唯一键、条件更新的并发语义仍然由 {@code -Pintegration} 那层打真库负责。
 *
 * <p>为什么不跑 Flyway：迁移里有 MySQL 专有的索引注释，H2 不认。
 * 表结构见 {@code src/test/resources/schema-h2.sql}。
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:duotodo;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:schema-h2.sql",
        // 测试专用，不是凭据；JwtService 要求密钥 ≥ 32 字节
        "app.jwt.secret=test-only-jwt-secret-0123456789abcdef",
        "app.wx.secret=test-only-wx-secret"
})
abstract class AbstractMapperSqlTest {

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected EventMapper eventMapper;

    @Autowired
    protected GoalItemMapper goalItemMapper;

    @Autowired
    protected GoalNoteMapper goalNoteMapper;

    @Autowired
    protected RelationMapper relationMapper;

    @Autowired
    protected InvitationMapper invitationMapper;

    @Autowired
    protected CompletionMapper completionMapper;

    @Autowired
    protected UserPushQuotaMapper userPushQuotaMapper;

    @BeforeEach
    void cleanDatabase() {
        // 按外键依赖倒序删，不然 H2 会拦
        jdbc.update("DELETE FROM `push_log`");
        jdbc.update("DELETE FROM `user_push_quota`");
        jdbc.update("DELETE FROM `comment`");
        jdbc.update("DELETE FROM `goal_note`");
        jdbc.update("DELETE FROM `goal_item`");
        jdbc.update("DELETE FROM `event`");
        jdbc.update("DELETE FROM `completion`");
        jdbc.update("DELETE FROM `goal`");
        jdbc.update("DELETE FROM `invitation`");
        jdbc.update("DELETE FROM `relation`");
        jdbc.update("DELETE FROM `sys_user`");
    }

    // ---------- 造数据 ----------

    protected long user(String nickname) {
        jdbc.update("INSERT INTO `sys_user` (`openid`, `nickname`, `avatar_url`) VALUES (?, ?, '')",
                "openid-" + nickname, nickname);
        return jdbc.queryForObject("SELECT `id` FROM `sys_user` WHERE `openid` = ?", Long.class,
                "openid-" + nickname);
    }

    protected long relation(long supervisedId, long supervisorId, int remainingCount) {
        jdbc.update("INSERT INTO `relation` (`supervised_id`, `supervisor_id`, `generation`, `status`, "
                        + "`remaining_count`) VALUES (?, ?, 1, 1, ?)",
                supervisedId, supervisorId, remainingCount);
        return relationIdOf(supervisedId, supervisorId);
    }

    /** 当前代次的 id —— goal / event 现在都必须挂到具体代次上。 */
    protected long relationIdOf(long supervisedId, long supervisorId) {
        return jdbc.queryForObject(
                "SELECT `id` FROM `relation` WHERE `supervised_id` = ? AND `supervisor_id` = ? "
                        + "ORDER BY `generation` DESC LIMIT 1",
                Long.class, supervisedId, supervisorId);
    }

    protected long goal(long supervisedId, long supervisorId, String title, String dueDate) {
        jdbc.update("INSERT INTO `goal` (`relation_id`, `supervised_id`, `supervisor_id`, `title`, "
                        + "`due_date`, `status`) VALUES (?, ?, ?, ?, ?, 0)",
                relationIdOf(supervisedId, supervisorId), supervisedId, supervisorId,
                title, Date.valueOf(dueDate));
        return lastId("goal");
    }

    protected long completion(long goalId, String note, String completedAt) {
        jdbc.update("INSERT INTO `completion` (`goal_id`, `note`, `completed_at`) VALUES (?, ?, ?)",
                goalId, note, Timestamp.valueOf(completedAt));
        return lastId("completion");
    }

    protected long event(long supervisedId, long supervisorId, int type, long goalId,
                         Long completionId, String createdAt, String confirmedAt) {
        // 默认收件人 = 监督者：绝大多数事件都是推给他的
        return event(supervisedId, supervisorId, supervisorId, type, goalId, completionId, createdAt, confirmedAt);
    }

    protected long event(long supervisedId, long supervisorId, long receiverId, int type, long goalId,
                         Long completionId, String createdAt, String confirmedAt) {
        jdbc.update("INSERT INTO `event` (`relation_id`, `supervised_id`, `supervisor_id`, `receiver_id`, "
                        + "`type`, `goal_id`, `completion_id`, `created_at`, `confirmed_at`) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                relationIdOf(supervisedId, supervisorId), supervisedId, supervisorId, receiverId,
                type, goalId, completionId,
                Timestamp.valueOf(createdAt),
                confirmedAt == null ? null : Timestamp.valueOf(confirmedAt));
        return lastId("event");
    }

    protected long comment(long eventId, long supervisorId, String content, String createdAt) {
        jdbc.update("INSERT INTO `comment` (`event_id`, `supervisor_id`, `content`, `created_at`) "
                        + "VALUES (?, ?, ?, ?)",
                eventId, supervisorId, content, Timestamp.valueOf(createdAt));
        return lastId("comment");
    }

    protected void goalItem(long goalId, String title, boolean done, int sortOrder) {
        jdbc.update("INSERT INTO `goal_item` (`goal_id`, `title`, `done`, `sort_order`) VALUES (?, ?, ?, ?)",
                goalId, title, done ? 1 : 0, sortOrder);
    }

    protected void goalNote(long goalId, long authorId, String content, String readAt) {
        jdbc.update("INSERT INTO `goal_note` (`goal_id`, `author_id`, `content`, `read_at`) VALUES (?, ?, ?, ?)",
                goalId, authorId, content, readAt == null ? null : Timestamp.valueOf(readAt));
    }

    private long lastId(String table) {
        // 单线程测试，用 MAX(id) 就够；H2 的 LAST_INSERT_ID() 跨连接不可靠
        return jdbc.queryForObject("SELECT MAX(`id`) FROM `" + table + "`", Long.class);
    }
}
