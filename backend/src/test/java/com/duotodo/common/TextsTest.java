package com.duotodo.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TextsTest {

    @Test
    @DisplayName("null 与空串都归一成空串")
    void nullAndEmpty() {
        assertThat(Texts.truncate(null, 20)).isEmpty();
        assertThat(Texts.truncate("", 20)).isEmpty();
    }

    @Test
    @DisplayName("没超长就原样返回")
    void withinLimit() {
        assertThat(Texts.truncate("背单词", 20)).isEqualTo("背单词");
    }

    @Test
    @DisplayName("正好等于上限不截断")
    void exactlyAtLimit() {
        String value = "字".repeat(20);

        assertThat(Texts.truncate(value, 20)).isEqualTo(value);
    }

    @Test
    @DisplayName("超长截断到上限")
    void truncates() {
        assertThat(Texts.truncate("字".repeat(25), 20)).hasSize(20);
    }

    @Test
    @DisplayName("按码点截断，emoji 不被劈成半个")
    void doesNotSplitEmoji() {
        String value = "😀".repeat(25);

        String truncated = Texts.truncate(value, 20);

        assertThat(truncated.codePointCount(0, truncated.length())).isEqualTo(20);
        assertThat(truncated).doesNotContain("�");
    }

    @Test
    @DisplayName("orDefault：null 时用兜底值")
    void orDefault() {
        assertThat(Texts.orDefault(null, "微信用户")).isEqualTo("微信用户");
        assertThat(Texts.orDefault("小明", "微信用户")).isEqualTo("小明");
    }
}
