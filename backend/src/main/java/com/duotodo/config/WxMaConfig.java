package com.duotodo.config;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.api.impl.WxMaServiceImpl;
import cn.binarywang.wx.miniapp.config.impl.WxMaDefaultConfigImpl;
import com.duotodo.common.AppProperties;
import lombok.RequiredArgsConstructor;
import me.chanjar.weixin.common.util.http.apache.DefaultApacheHttpClientBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 微信小程序 SDK 配置。
 */
@Configuration
@RequiredArgsConstructor
public class WxMaConfig {

    private final AppProperties appProperties;

    @Bean
    public WxMaService wxMaService() {
        int timeout = appProperties.getWechat().getTimeoutMillis();

        WxMaDefaultConfigImpl config = new WxMaDefaultConfigImpl();
        config.setAppid(appProperties.getWx().getAppid());
        config.setSecret(appProperties.getWx().getSecret());

        // 超时是硬要求 —— 不能让微信拖垮我们的线程
        DefaultApacheHttpClientBuilder httpClientBuilder = DefaultApacheHttpClientBuilder.get();
        httpClientBuilder.setConnectionTimeout(timeout);
        httpClientBuilder.setConnectionRequestTimeout(timeout);
        httpClientBuilder.setSoTimeout(timeout);
        config.setApacheHttpClientBuilder(httpClientBuilder);

        // 不重试："错过就错过"，重试只会放大失败
        config.setMaxRetryTimes(0);
        config.setRetrySleepMillis(0);

        WxMaService service = new WxMaServiceImpl();
        service.setWxMaConfig(config);
        return service;
    }
}
