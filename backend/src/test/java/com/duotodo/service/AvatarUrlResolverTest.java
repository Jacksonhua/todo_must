package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AvatarUrlResolverTest {

    private final AvatarUrlResolver resolver = new AvatarUrlResolver();

    @Test
    @DisplayName("没有 HTTP 请求上下文时原样返回 —— 单元测试/定时任务里没有 Host 可拼")
    void keepsRelativeWithoutRequestContext() {
        assertThat(resolver.toAbsolute("/uploads/a.png")).isEqualTo("/uploads/a.png");
    }

    @Test
    @DisplayName("空值 → 空串（前端拿到空串就走首字母兜底，不会拼出半个地址）")
    void blankBecomesEmpty() {
        assertThat(resolver.toAbsolute(null)).isEmpty();
        assertThat(resolver.toAbsolute("")).isEmpty();
        assertThat(resolver.toAbsolute("   ")).isEmpty();
    }

    @Test
    @DisplayName("已经是绝对地址就不动它 —— 避免拼成 http://host/http://host/x")
    void keepsAbsoluteUntouched() {
        assertThat(resolver.toAbsolute("http://192.168.1.4:8080/uploads/a.png"))
                .isEqualTo("http://192.168.1.4:8080/uploads/a.png");
        assertThat(resolver.toAbsolute("https://duotodo.example.com/uploads/a.png"))
                .isEqualTo("https://duotodo.example.com/uploads/a.png");
    }

    @Test
    @DisplayName("绝对地址还原成相对路径再入库 —— 换域名后库里的地址不能作废")
    void toRelativeStripsHost() {
        assertThat(resolver.toRelative("http://192.168.1.4:8080/uploads/a.png")).isEqualTo("/uploads/a.png");
        assertThat(resolver.toRelative("https://duotodo.example.com/uploads/a.png")).isEqualTo("/uploads/a.png");
    }

    @Test
    @DisplayName("本来就是相对路径的，toRelative 不动它")
    void toRelativeKeepsRelative() {
        assertThat(resolver.toRelative("/uploads/a.png")).isEqualTo("/uploads/a.png");
        assertThat(resolver.toRelative(null)).isNull();
    }
}
