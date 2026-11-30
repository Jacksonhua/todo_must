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
    @DisplayName("没配模板时返回空 id —— 推送降级站内，而不是抛异常")
    void missingTemplateHasEmptyId() {
        AppProperties properties = new AppProperties();

        assertThat(properties.getWechat().template(PushTemplate.DAILY).getTemplateId()).isEmpty();
    }

    @Test
    @DisplayName("模板字段名与微信后台「服务状态提醒」一致")
    void templateFieldNamesMatchWechatTemplate() {
        AppProperties.Subscribe subscribe = new AppProperties.Subscribe();

        assertThat(subscribe.getFieldGoal()).isEqualTo("thing1");
        assertThat(subscribe.getFieldNickname()).isEqualTo("thing2");
        assertThat(subscribe.getFieldStatus()).isEqualTo("phrase3");
        assertThat(subscribe.getFieldTime()).isEqualTo("thing4");
    }

    @Test
    @DisplayName("没配模板时返回的是独立实例，改它不会污染下一次调用")
    void missingTemplateIsNotShared() {
        AppProperties properties = new AppProperties();

        properties.getWechat().template(PushTemplate.DAILY).setTemplateId("偷偷改掉");

        assertThat(properties.getWechat().template(PushTemplate.DAILY).getTemplateId()).isEmpty();
    }

    @Test
    @DisplayName("模板代号反查：写错的键直接抛，不静默忽略")
    void unknownTemplateKeyThrows() {
        assertThatThrownBy(() -> PushTemplate.of("broke"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("broke");
    }
}
