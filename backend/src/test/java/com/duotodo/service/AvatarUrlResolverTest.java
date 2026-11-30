package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AvatarUrlResolverTest {

    private final AvatarUrlResolver resolver = new AvatarUrlResolver();

    @Test
    @DisplayName("出参是相对路径 —— 后端不拼域名，前端用 BASE_URL 拼")
    void outputStaysRelative() {
        assertThat(resolver.toPath("/uploads/a.png")).isEqualTo("/uploads/a.png");
    }

    @Test
    @DisplayName("历史绝对地址还原成相对路径，旧的 http 地址不会再漏出去")
    void absoluteBecomesRelative() {
        assertThat(resolver.toPath("http://wx.whhlovexmy.cn/uploads/a.png")).isEqualTo("/uploads/a.png");
        assertThat(resolver.toPath("https://duotodo.example.com/uploads/a.png")).isEqualTo("/uploads/a.png");
    }

    @Test
    @DisplayName("空值出参统一成空串（前端拿到空串走首字母兜底）")
    void blankBecomesEmpty() {
        assertThat(resolver.toPath(null)).isEmpty();
        assertThat(resolver.toPath("")).isEmpty();
        assertThat(resolver.toPath("   ")).isEmpty();
    }

    @Test
    @DisplayName("客户端回传绝对地址时入库前还原成相对路径 —— 换域名后库里的地址不能作废")
    void toRelativeStripsHost() {
        assertThat(resolver.toRelative("http://192.168.1.4:8080/uploads/a.png")).isEqualTo("/uploads/a.png");
        assertThat(resolver.toRelative("https://duotodo.example.com/uploads/a.png")).isEqualTo("/uploads/a.png");
    }

    @Test
    @DisplayName("无法解析的绝对地址原样返回，交给上层按非法路径拒绝")
    void unparsableAbsoluteIsReturnedAsIs() {
        String bad = "http://exa mple.com/uploads/a.png";

        assertThat(resolver.toRelative(bad)).isEqualTo(bad);
    }

    @Test
    @DisplayName("本来就是相对路径的，toRelative 不动它")
    void toRelativeKeepsRelative() {
        assertThat(resolver.toRelative("/uploads/a.png")).isEqualTo("/uploads/a.png");
        assertThat(resolver.toRelative(null)).isNull();
    }
}
