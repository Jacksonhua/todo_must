package com.duotodo.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("ok 返回 code=0、message=ok")
    void ok() {
        R<String> response = R.ok("payload");

        assertThat(response.getCode()).isZero();
        assertThat(response.getMessage()).isEqualTo("ok");
        assertThat(response.getData()).isEqualTo("payload");
    }

    @Test
    @DisplayName("无 data 的 ok 仍然是 code=0")
    void okWithoutData() {
        R<Void> response = R.ok();

        assertThat(response.getCode()).isZero();
        assertThat(response.getData()).isNull();
    }

    @Test
    @DisplayName("error 使用错误码的默认文案")
    void errorWithDefaultMessage() {
        R<Void> response = R.error(ErrorCode.GOAL_NOT_FOUND);

        assertThat(response.getCode()).isEqualTo(40402);
        assertThat(response.getMessage()).isEqualTo("目标不存在");
        assertThat(response.getData()).isNull();
    }

    @Test
    @DisplayName("error 可以覆盖文案")
    void errorWithCustomMessage() {
        R<Void> response = R.error(ErrorCode.GOAL_NOT_FOUND, "目标 42 不存在");

        assertThat(response.getCode()).isEqualTo(40402);
        assertThat(response.getMessage()).isEqualTo("目标 42 不存在");
    }

    @Test
    @DisplayName("序列化后 code / message / data 三个字段永远存在")
    void serializedShapeIsStable() throws Exception {
        String json = objectMapper.writeValueAsString(R.ok());

        assertThat(json).contains("\"code\":0").contains("\"message\":\"ok\"").contains("\"data\":null");
    }
}
