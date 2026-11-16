package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

class AvatarStorageTest {

    @TempDir
    Path tempDir;

    private AvatarStorage storage;

    @BeforeEach
    void setUp() {
        AppProperties appProperties = new AppProperties();
        appProperties.getUpload().setDirectory(tempDir.toString());
        storage = new AvatarStorage(appProperties);
    }

    @Test
    @DisplayName("存一张 png：返回 /uploads/ 路径，文件真的落盘了")
    void storesPng() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1, 2, 3});

        String url = storage.store(file);

        assertThat(url).startsWith("/uploads/").endsWith(".png");
        assertThat(Files.list(tempDir)).hasSize(1);
        assertThat(Files.readAllBytes(tempDir.resolve(url.substring("/uploads/".length()))))
                .containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("文件名不保留原始名 —— 防止路径穿越")
    void doesNotKeepOriginalName() {
        MockMultipartFile file = new MockMultipartFile("file", "../../evil.png", "image/png", new byte[] {1});

        String url = storage.store(file);

        assertThat(url).doesNotContain("..").doesNotContain("evil");
    }

    @Test
    @DisplayName("文件名没有扩展名 → 当成 png")
    void fallsBackToPng() {
        MockMultipartFile file = new MockMultipartFile("file", "no-extension", "image/png", new byte[] {1});

        String url = storage.store(file);

        assertThat(url).endsWith(".png");
    }

    @Test
    @DisplayName("存不进去 → 42210")
    void storeFailureIsBusinessError() throws Exception {
        // 把目录指向一个已存在的**文件**，createDirectories 就会失败
        Path notADirectory = tempDir.resolve("blocker");
        Files.write(notADirectory, new byte[] {1});
        AppProperties appProperties = new AppProperties();
        appProperties.getUpload().setDirectory(notADirectory.toString());
        AvatarStorage broken = new AvatarStorage(appProperties);
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1});

        assertThatThrownBy(() -> broken.store(file))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_STORE_FAILED);
    }

    @Test
    @DisplayName("空文件 → 42206")
    void rejectsEmpty() {
        MultipartFile file = mock(MultipartFile.class);
        org.mockito.Mockito.when(file.isEmpty()).thenReturn(true);

        assertThatThrownBy(() -> storage.store(file))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_EMPTY);
    }

    @Test
    @DisplayName("超过大小上限 → 42207")
    void rejectsTooLarge() {
        AppProperties appProperties = new AppProperties();
        appProperties.getUpload().setDirectory(tempDir.toString());
        appProperties.getUpload().setMaxAvatarBytes(10);
        AvatarStorage smallLimit = new AvatarStorage(appProperties);
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", new byte[100]);

        assertThatThrownBy(() -> smallLimit.store(file))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_TOO_LARGE);
    }

    @Test
    @DisplayName("扩展名不在白名单 → 42208")
    void rejectsUnknownExtension() {
        MockMultipartFile file = new MockMultipartFile("file", "me.exe", "application/octet-stream", new byte[] {1});

        assertThatThrownBy(() -> storage.store(file))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_TYPE_NOT_ALLOWED);
    }
}
