package com.duotodo.common;

import static org.assertj.core.api.Assertions.assertThat;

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
}
