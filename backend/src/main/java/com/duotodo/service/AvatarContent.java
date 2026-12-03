package com.duotodo.service;

import java.io.InputStream;

/**
 * 一张头像的读取结果。
 *
 * <p>{@code content} 由调用方负责关闭（Controller 交给
 * {@code InputStreamResource} 写完后自动关）。
 */
public record AvatarContent(InputStream content, String contentType, long contentLength) {
}
