package com.duotodo.config;

import com.duotodo.common.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置。
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final RateLimitInterceptor rateLimitInterceptor;
    private final AppProperties appProperties;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(rateLimitInterceptor)
                .addPathPatterns("/api/**");
    }

    /**
     * 把头像目录映射成静态资源。
     *
     * <p>小程序拿到的是**相对路径**，拼上自己的域名就能访问 ✓
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String prefix = appProperties.getUpload().getUrlPrefix();
        String directory = appProperties.getUpload().getDirectory();
        registry.addResourceHandler(prefix + "**")
                .addResourceLocations("file:" + directory + "/");
    }
}
