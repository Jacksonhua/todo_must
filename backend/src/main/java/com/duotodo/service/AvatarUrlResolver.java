package com.duotodo.service;

import java.net.URI;
import java.net.URISyntaxException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 头像路径的进出口。
 *
 * <p><b>库里、接口出参都是相对路径</b>（{@code /uploads/xxx.jpg}）。
 * 后端不拼域名/协议：反向代理后 Tomcat 看到的是 HTTP，拼出来就是
 * {@code http://...}，小程序会按混合内容拦掉；而且换个域名/协议，后端也得跟着改。
 *
 * <p>绝对地址由前端用 {@code config.BASE_URL} 拼（{@code utils/url.js} 的
 * {@code absolute()}）—— 换域名只改前端一处配置。
 */
@Slf4j
@Component
public class AvatarUrlResolver {

    private static final String HTTP = "http://";
    private static final String HTTPS = "https://";

    /**
     * 客户端传上来的地址 → 相对路径。
     *
     * <p>上传接口返回的是相对路径，但老版本/外部调用可能回传绝对地址，
     * 所以入库前统一还原成相对路径 —— 否则换个域名之后库里的地址就全废了。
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

    /**
     * 出参用：把历史遗留的绝对地址也还原成相对路径，空值统一成空串。
     */
    public String toPath(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        String relative = toRelative(url);
        return relative == null ? "" : relative;
    }

    private boolean isAbsolute(String value) {
        return value.regionMatches(true, 0, HTTP, 0, HTTP.length())
                || value.regionMatches(true, 0, HTTPS, 0, HTTPS.length());
    }
}
