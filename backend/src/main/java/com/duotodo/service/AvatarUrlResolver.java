package com.duotodo.service;

import java.net.URI;
import java.net.URISyntaxException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * 头像地址的进出口。
 *
 * <p><b>库里永远存相对路径</b>（{@code /uploads/xxx.jpg}），<b>出去的时候补成绝对地址</b>。
 *
 * <p>为什么要在服务端补：小程序里 {@code <image src="/uploads/xxx.jpg">} 的相对路径
 * 会被当成**包内本地文件** —— 不联网、直接失败、界面上留一个空白圆，
 * 而且服务端一条请求都收不到，非常难查。
 * 让每个页面都记得调一次前端工具函数，这种事迟早会漏；
 * 在出口统一补上，前端就不可能忘。
 */
@Slf4j
@Component
public class AvatarUrlResolver {

    private static final String HTTP = "http://";
    private static final String HTTPS = "https://";

    /**
     * 相对路径 → 绝对地址。
     *
     * <p>没有 HTTP 请求上下文时（单元测试、定时任务）原样返回 —— 那时候没有 Host 可拼。
     */
    public String toAbsolute(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        if (isAbsolute(path)) {
            return path;
        }
        try {
            return ServletUriComponentsBuilder.fromCurrentContextPath()
                    .path(path.startsWith("/") ? path : "/" + path)
                    .toUriString();
        } catch (IllegalStateException noRequestContext) {
            return path;
        }
    }

    /**
     * 客户端传上来的地址 → 相对路径。
     *
     * <p>上传接口返回的是绝对地址，前端原样回传，所以要还原成相对路径再入库 ——
     * 否则换个域名（内网 IP → 正式域名）之后，库里的绝对地址就全废了。
     */
    public String toRelative(String url) {
        if (url == null || url.isBlank()) {
            return url;
        }
        if (!isAbsolute(url)) {
            return url;
        }
        try {
            return new URI(url).getPath();
        } catch (URISyntaxException ex) {
            // 解析不了就当成非法路径丢回去，让上层按"路径不合法"拒掉
            log.warn("头像地址无法解析为 URI，按非法处理");
            return url;
        }
    }

    private boolean isAbsolute(String value) {
        return value.regionMatches(true, 0, HTTP, 0, HTTP.length())
                || value.regionMatches(true, 0, HTTPS, 0, HTTPS.length());
    }
}
