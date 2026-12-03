package com.duotodo.service;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.volcengine.tos.TOSV2;
import com.volcengine.tos.TosException;
import com.volcengine.tos.model.object.GetObjectV2Input;
import com.volcengine.tos.model.object.GetObjectV2Output;
import com.volcengine.tos.model.object.ObjectMetaRequestOptions;
import com.volcengine.tos.model.object.PutObjectInput;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * 头像文件的存取。
 *
 * <p><b>对外契约不变</b>：库里、接口里仍然是 {@code /uploads/xxx.png}。
 * 内部实现换成火山引擎 TOS：上传写对象存储，读取优先从 TOS 拉，
 * 只有历史遗留的本地文件才回退到磁盘。
 *
 * <p>URL 前缀与对象 key 一一对应（{@code /uploads/a.png} ↔ {@code uploads/a.png}），
 * 这样换成 CDN / 换桶都不用动数据库。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AvatarStorage {

    /** 允许的图片扩展名（白名单，不信任客户端给的类型）。 */
    private static final List<String> ALLOWED_EXTENSIONS = List.of("png", "jpg", "jpeg", "gif", "webp");

    /** 只接受 UUID 文件名，挡掉路径穿越和编码过的分隔符。 */
    private static final Pattern SAFE_FILENAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");

    private final AppProperties appProperties;
    private final ObjectProvider<TOSV2> tosClientProvider;

    /**
     * 存一张头像，返回可访问的相对路径（形如 {@code /uploads/xxx.png}）。
     */
    public String store(MultipartFile file) {
        validate(file);
        String filename = UUID.randomUUID().toString().replace("-", "") + "." + extensionOf(file.getOriginalFilename());
        TOSV2 client = requireTosClient();
        String key = objectKey(filename);

        try (InputStream in = file.getInputStream()) {
            ObjectMetaRequestOptions options = new ObjectMetaRequestOptions()
                    .setContentType(contentTypeOf(null, filename))
                    .setContentLength(file.getSize());
            PutObjectInput input = new PutObjectInput()
                    .setBucket(appProperties.getTos().getBucket())
                    .setKey(key)
                    .setContentLength(file.getSize())
                    .setOptions(options)
                    .setContent(in);
            client.putObject(input);
            return appProperties.getUpload().getUrlPrefix() + filename;
        } catch (TosException ex) {
            log.error("上传头像到 TOS 失败 key={}", key, ex);
            throw new BusinessException(ErrorCode.AVATAR_STORAGE_UNAVAILABLE);
        } catch (IOException ex) {
            log.error("读取上传的头像失败 filename={}", filename, ex);
            throw new BusinessException(ErrorCode.AVATAR_STORE_FAILED);
        }
    }

    /**
     * 读一张头像。先查 TOS，404 再回退本地历史文件。
     *
     * @return 找不到（或文件名不合法）时返回 {@code null}，由 Controller 转 404
     */
    public AvatarContent load(String filename) {
        if (!isSafeFilename(filename)) {
            return null;
        }

        TOSV2 client = tosClientProvider.getIfAvailable();
        if (client != null) {
            String key = objectKey(filename);
            try {
                GetObjectV2Output output = client.getObject(new GetObjectV2Input()
                        .setBucket(appProperties.getTos().getBucket())
                        .setKey(key));
                if (output.getContent() == null) {
                    log.warn("TOS 返回空内容 key={}，按不存在处理", key);
                    return loadLocal(filename);
                }
                return new AvatarContent(
                        output.getContent(),
                        contentTypeOf(output.getContentType(), filename),
                        output.getContentLength());
            } catch (TosException ex) {
                if (ex.getStatusCode() != 404) {
                    log.error("从 TOS 读取头像失败 key={} status={}", key, ex.getStatusCode(), ex);
                    throw new BusinessException(ErrorCode.AVATAR_STORAGE_UNAVAILABLE);
                }
                // 404：老头像可能还在本地盘，继续往下兜底
            }
        }
        return loadLocal(filename);
    }

    private void validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.AVATAR_EMPTY);
        }
        if (file.getSize() > appProperties.getUpload().getMaxAvatarBytes()) {
            throw new BusinessException(ErrorCode.AVATAR_TOO_LARGE);
        }
        if (!ALLOWED_EXTENSIONS.contains(extensionOf(file.getOriginalFilename()))) {
            throw new BusinessException(ErrorCode.AVATAR_TYPE_NOT_ALLOWED);
        }
    }

    private TOSV2 requireTosClient() {
        TOSV2 client = tosClientProvider.getIfAvailable();
        if (client == null) {
            log.error("TOS 未启用，拒绝上传头像");
            throw new BusinessException(ErrorCode.AVATAR_STORAGE_UNAVAILABLE);
        }
        return client;
    }

    private AvatarContent loadLocal(String filename) {
        Path directory = Path.of(appProperties.getUpload().getDirectory()).toAbsolutePath().normalize();
        Path file = directory.resolve(filename).normalize();
        if (!file.startsWith(directory) || !Files.isRegularFile(file)) {
            return null;
        }
        try {
            return new AvatarContent(Files.newInputStream(file), contentTypeOf(null, filename), Files.size(file));
        } catch (IOException ex) {
            log.error("读取本地历史头像失败 filename={}", filename, ex);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR);
        }
    }

    private String objectKey(String filename) {
        return appProperties.getTos().getKeyPrefix() + filename;
    }

    private boolean isSafeFilename(String filename) {
        return filename != null && SAFE_FILENAME.matcher(filename).matches() && !filename.contains("..");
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

    /**
     * 优先用对象存储返回的类型；拿不到就按扩展名推断，不信任客户端上传的 Content-Type。
     */
    private String contentTypeOf(String storedType, String filename) {
        if (storedType != null && !storedType.isBlank() && !"application/octet-stream".equals(storedType)) {
            return storedType;
        }
        return switch (extensionOf(filename)) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "webp" -> "image/webp";
            default -> "application/octet-stream";
        };
    }
}
