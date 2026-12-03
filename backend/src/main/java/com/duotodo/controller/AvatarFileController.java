package com.duotodo.controller;

import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.duotodo.service.AvatarContent;
import com.duotodo.service.AvatarStorage;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 头像读取。
 *
 * <p>URL 仍然是 {@code /uploads/xxx.png}，小程序完全不用改；
 * 后端在这里从 TOS 取流，只有历史文件才回退本地磁盘。
 */
@RestController
@RequiredArgsConstructor
public class AvatarFileController {

    private final AvatarStorage avatarStorage;

    @GetMapping("/uploads/{filename:.+}")
    public ResponseEntity<InputStreamResource> get(@PathVariable String filename) {
        AvatarContent content = avatarStorage.load(filename);
        if (content == null) {
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        }

        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                // 文件名是 UUID，内容不会变，可以放心让客户端长期缓存
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
        if (content.contentLength() >= 0) {
            builder.contentLength(content.contentLength());
        }
        return builder.body(new InputStreamResource(content.content()));
    }
}
