package com.duotodo.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AppPropertiesTest {

    @Test
    @DisplayName("默认时区是 Asia/Shanghai —— 不跟设备时区走")
    void defaultZone() {
        AppProperties properties = new AppProperties();

        assertThat(properties.getTime().getZone()).isEqualTo("Asia/Shanghai");
    }

    @Test
    @DisplayName("时区可以覆盖")
    void zoneIsConfigurable() {
        AppProperties properties = new AppProperties();

        properties.getTime().setZone("UTC");

        assertThat(properties.getTime().getZone()).isEqualTo("UTC");
    }

    @Test
    @DisplayName("两个模板各自独立：daily 有 id 不影响 break")
    void templatesAreIndependent() {
        AppProperties properties = new AppProperties();
        AppProperties.Subscribe daily = new AppProperties.Subscribe();
        daily.setTemplateId("tmpl-daily");
        properties.getWechat().getTemplates().put(PushTemplate.DAILY.getKey(), daily);

        assertThat(properties.getWechat().template(PushTemplate.DAILY).getTemplateId())
                .isEqualTo("tmpl-daily");
        // 没配 break 时拿到空 id —— 推送据此降级站内，而不是抛异常把业务打挂
        assertThat(properties.getWechat().template(PushTemplate.BREAK).getTemplateId()).isEmpty();
    }

    @Test
    @DisplayName("没配模板时返回的是独立实例，改它不会污染下一次调用")
    void missingTemplateIsNotShared() {
        AppProperties properties = new AppProperties();

        properties.getWechat().template(PushTemplate.BREAK).setTemplateId("偷偷改掉");

        assertThat(properties.getWechat().template(PushTemplate.BREAK).getTemplateId()).isEmpty();
    }

    @Test
    @DisplayName("模板代号反查：写错的键直接抛，不静默忽略")
    void unknownTemplateKeyThrows() {
        assertThatThrownBy(() -> PushTemplate.of("broke"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("broke");
    }
}
