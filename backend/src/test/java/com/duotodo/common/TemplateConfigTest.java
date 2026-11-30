package com.duotodo.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * 前后端模板 id 必须**同一个**。
 *
 * <p>对不上不会报错，只会静默失效：前端按 A 模板拿授权，后端拿 B 模板发消息，
 * 微信必然返回 43101，而且日志里只有错误码，看不出是「配错了」。
 * 所以这里直接读两边的配置文件比对，把这类事故挡在合并前。
 */
class TemplateConfigTest {

    private static final String TEMPLATE_KEY = "daily";

    @Test
    @DisplayName("application.yml 与 miniprogram/config.js 的模板 id 一致")
    void frontendAndBackendUseSameTemplate() throws Exception {
        Path frontend = Path.of("..", "miniprogram", "config.js");
        // 只 checkout 了 backend 时跳过 —— 这是跨目录的一致性检查，不是后端自身的约束
        Assumptions.assumeTrue(Files.exists(frontend), "没有 miniprogram 目录，跳过跨端一致性检查");

        String backendId = backendTemplateId();
        String frontendId = frontendTemplateId(frontend);

        assertThat(backendId).isNotBlank();
        assertThat(frontendId).isEqualTo(backendId);
    }

    @SuppressWarnings("unchecked")
    private String backendTemplateId() throws Exception {
        try (InputStream in = Files.newInputStream(Path.of("src", "main", "resources", "application.yml"))) {
            Map<String, Object> root = new Yaml().load(in);
            Map<String, Object> app = (Map<String, Object>) root.get("app");
            Map<String, Object> wechat = (Map<String, Object>) app.get("wechat");
            Map<String, Object> templates = (Map<String, Object>) wechat.get("templates");
            Map<String, Object> daily = (Map<String, Object>) templates.get(TEMPLATE_KEY);
            return placeholderDefault(String.valueOf(daily.get("template-id")));
        }
    }

    /**
     * 形如 {@code ${WX_TEMPLATE_DAILY_ID:真实值}} 时取冒号后面的默认值。
     *
     * <p>这个默认值就是「没人设环境变量时实际会用的那个 id」—— 要跟前端比对的是它。
     */
    private String placeholderDefault(String raw) {
        Matcher matcher = Pattern.compile("^\\$\\{[^:}]+:(.*)}$").matcher(raw);
        return matcher.matches() ? matcher.group(1) : raw;
    }

    private String frontendTemplateId(Path config) throws Exception {
        String source = Files.readString(config, StandardCharsets.UTF_8);
        Matcher matcher = Pattern.compile("SUBSCRIBE_TEMPLATE_ID\\s*=\\s*'([^']*)'").matcher(source);
        assertThat(matcher.find()).as("config.js 里没有 SUBSCRIBE_TEMPLATE_ID").isTrue();
        return matcher.group(1);
    }
}
