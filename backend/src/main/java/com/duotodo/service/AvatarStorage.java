package com.duotodo.service;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 头像文件的存放。
 *
 * <p>微信的 {@code chooseAvatar} 给的是**手机本地临时路径**，必须由前端上传上来才能存。
 *
 * <p>存本地磁盘（单实例够用）。多实例部署时要换成对象存储 ——
 * 见 {@code docs/todo.md} 的技术债。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AvatarStorage {

    /** 允许的图片扩展名（白名单，不信任客户端给的类型）。 */
    private static final List<String> ALLOWED_EXTENSIONS = List.of("png", "jpg", "jpeg", "gif", "webp");

    private final AppProperties appProperties;

    /**
     * 存一张头像，返回可访问的相对路径（形如 {@code /uploads/xxx.png}）。
     */
    public String store(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.AVATAR_EMPTY);
        }
        if (file.getSize() > appProperties.getUpload().getMaxAvatarBytes()) {
            throw new BusinessException(ErrorCode.AVATAR_TOO_LARGE);
        }

        String extension = extensionOf(file.getOriginalFilename());
        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new BusinessException(ErrorCode.AVATAR_TYPE_NOT_ALLOWED);
        }

        String filename = UUID.randomUUID().toString().replace("-", "") + "." + extension;
        try {
            Path directory = Path.of(appProperties.getUpload().getDirectory());
            Files.createDirectories(directory);
            Path target = directory.resolve(filename);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return appProperties.getUpload().getUrlPrefix() + filename;
        } catch (IOException ex) {
            log.error("保存头像失败 filename={}", filename, ex);
            throw new BusinessException(ErrorCode.AVATAR_STORE_FAILED);
        }
    }

    /**
     * 从原始文件名里取扩展名（小写）。取不到就用 png。
     */
    private String extensionOf(String originalFilename) {
        if (originalFilename == null) {
            return "png";
        }
        int dot = originalFilename.lastIndexOf('.');
        if (dot < 0 || dot == originalFilename.length() - 1) {
            return "png";
        }
        return originalFilename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }
}
