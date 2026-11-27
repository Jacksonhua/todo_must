package com.duotodo.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.duotodo.entity.EventType;
import com.duotodo.entity.PushLog;
import com.duotodo.entity.PushResult;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 推送审计日志：一条尝试一行。 */
class PushLogMapperSqlTest extends AbstractMapperSqlTest {

    @Autowired
    private PushLogMapper pushLogMapper;

    @Test
    @DisplayName("推送日志：模板、结果枚举、错误码、时间都能落库")
    void insertAndRead() {
        long supervisedId = user("小A");
        long supervisorId = user("小B");
        relation(supervisedId, supervisorId, 0);
        long goalId = goal(supervisedId, supervisorId, "背单词", "2026-11-14");
        long eventId = event(supervisedId, supervisorId, EventType.COMPLETED.getCode(), goalId, null,
                "2026-11-14 10:00:00", null);

        PushLog log = new PushLog();
        log.setEventId(eventId);
        log.setTemplateId("template-1");
        log.setResult(PushResult.FAILED);
        log.setErrorCode(43101);
        log.setCreatedAt(LocalDateTime.of(2026, 11, 14, 10, 0));
        pushLogMapper.insert(log);

        PushLog loaded = pushLogMapper.selectById(log.getId());
        assertThat(loaded.getEventId()).isEqualTo(eventId);
        assertThat(loaded.getTemplateId()).isEqualTo("template-1");
        assertThat(loaded.getResult()).isEqualTo(PushResult.FAILED);
        assertThat(loaded.getErrorCode()).isEqualTo(43101);
        assertThat(loaded.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 11, 14, 10, 0));
    }
}
