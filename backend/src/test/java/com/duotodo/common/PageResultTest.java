package com.duotodo.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PageResultTest {

    @Test
    @DisplayName("of 保留列表与总数")
    void of() {
        PageResult<String> page = PageResult.of(List.of("a", "b"), 12L, 2, 10);

        assertThat(page.getList()).containsExactly("a", "b");
        assertThat(page.getTotal()).isEqualTo(12L);
        assertThat(page.getPage()).isEqualTo(2);
        assertThat(page.getSize()).isEqualTo(10);
    }

    @Test
    @DisplayName("empty 返回空列表且总数为 0")
    void empty() {
        PageResult<String> page = PageResult.empty(1, 20);

        assertThat(page.getList()).isEmpty();
        assertThat(page.getTotal()).isZero();
        assertThat(page.getPage()).isEqualTo(1);
        assertThat(page.getSize()).isEqualTo(20);
    }
}
