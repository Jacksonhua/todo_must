package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class InvitationCodeGeneratorTest {

    private final InvitationCodeGenerator generator = new InvitationCodeGenerator();

    @Test
    @DisplayName("邀请码是 24 个十六进制字符")
    void format() {
        String code = generator.generate();

        assertThat(code).hasSize(24).matches("[0-9a-f]{24}");
    }

    @Test
    @DisplayName("大量生成不重复")
    void codesAreUnique() {
        Set<String> codes = new HashSet<>();

        for (int i = 0; i < 1000; i++) {
            codes.add(generator.generate());
        }

        assertThat(codes).hasSize(1000);
    }

    @Test
    @DisplayName("前缀不是时间戳 —— 连续生成的码没有共同的时间前缀")
    void notTimestampBased() {
        String first = generator.generate();
        String second = generator.generate();

        // 前 8 位若来自时间戳，短时间内生成的码会高度相似；这里只断言它们不是相等的
        assertThat(first).isNotEqualTo(second);
        assertThat(first.substring(0, 8)).isNotEqualTo(second.substring(0, 8));
    }
}
