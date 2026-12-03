package com.duotodo.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.duotodo.common.AppProperties;
import com.duotodo.common.BusinessException;
import com.duotodo.common.ErrorCode;
import com.volcengine.tos.TOSV2;
import com.volcengine.tos.TosException;
import com.volcengine.tos.model.object.GetObjectV2Output;
import com.volcengine.tos.model.object.PutObjectInput;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

@SuppressWarnings("unchecked")
class AvatarStorageTest {

    @TempDir
    Path tempDir;

    private AppProperties appProperties;
    private TOSV2 tos;
    private ObjectProvider<TOSV2> tosProvider;
    private AvatarStorage storage;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        appProperties.getUpload().setDirectory(tempDir.toString());
        appProperties.getTos().setBucket("bucket");
        appProperties.getTos().setKeyPrefix("uploads/");

        tos = mock(TOSV2.class);
        tosProvider = mock(ObjectProvider.class);
        when(tosProvider.getIfAvailable()).thenReturn(tos);
        storage = new AvatarStorage(appProperties, tosProvider);
    }

    @Test
    @DisplayName("存一张 png：写 TOS，key 和 URL 前缀对应，本地不落盘")
    void storesPngToTos() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1, 2, 3});

        String url = storage.store(file);

        assertThat(url).startsWith("/uploads/").endsWith(".png");

        ArgumentCaptor<PutObjectInput> captor = ArgumentCaptor.forClass(PutObjectInput.class);
        verify(tos).putObject(captor.capture());
        PutObjectInput input = captor.getValue();
        assertThat(input.getBucket()).isEqualTo("bucket");
        assertThat(input.getKey()).startsWith("uploads/").endsWith(".png");
        assertThat(input.getContent()).isNotNull();
        assertThat(input.getOptions().getContentType()).isEqualTo("image/png");
        assertThat(input.getContentLength()).isEqualTo(3);

        assertThat(tempDir.resolve(url.substring("/uploads/".length()))).doesNotExist();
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
    @DisplayName("TOS 写入失败 → 50303")
    void storeFailureIsStorageUnavailable() {
        when(tos.putObject(any())).thenThrow(new TosException("boom", null));
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1});

        assertThatThrownBy(() -> storage.store(file))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_STORAGE_UNAVAILABLE);
    }

    @Test
    @DisplayName("TOS 没启用 → 上传直接失败，不退回本地盘")
    void rejectsWhenTosDisabled() {
        when(tosProvider.getIfAvailable()).thenReturn(null);
        MockMultipartFile file = new MockMultipartFile("file", "me.png", "image/png", new byte[] {1});

        assertThatThrownBy(() -> storage.store(file))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_STORAGE_UNAVAILABLE);
    }

    @Test
    @DisplayName("空文件 → 42206")
    void rejectsEmpty() {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(true);

        assertThatThrownBy(() -> storage.store(file))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_EMPTY);
    }

    @Test
    @DisplayName("超过大小上限 → 42207")
    void rejectsTooLarge() {
        appProperties.getUpload().setMaxAvatarBytes(10);
        AvatarStorage smallLimit = new AvatarStorage(appProperties, tosProvider);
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

    @Test
    @DisplayName("读头像：从 TOS 拉流，返回类型和长度")
    void loadsFromTos() throws Exception {
        GetObjectV2Output output = mock(GetObjectV2Output.class);
        when(output.getContent()).thenReturn(new ByteArrayInputStream(new byte[] {1, 2, 3}));
        when(output.getContentType()).thenReturn("image/png");
        when(output.getContentLength()).thenReturn(3L);
        when(tos.getObject(any())).thenReturn(output);

        AvatarContent content = storage.load("abc.png");

        assertThat(content.contentType()).isEqualTo("image/png");
        assertThat(content.contentLength()).isEqualTo(3);
        assertThat(content.content().readAllBytes()).containsExactly(1, 2, 3);
        verify(tos).getObject(org.mockito.ArgumentMatchers.argThat(
                input -> "uploads/abc.png".equals(input.getKey())));
    }

    @Test
    @DisplayName("TOS 里没有这张图 → 回退本地历史文件")
    void fallsBackToLocalOnTos404() throws Exception {
        Path legacy = tempDir.resolve("old.png");
        Files.write(legacy, new byte[] {7, 8});
        TosException notFound = mock(TosException.class);
        when(notFound.getStatusCode()).thenReturn(404);
        when(tos.getObject(any())).thenThrow(notFound);

        AvatarContent content = storage.load("old.png");

        assertThat(content.contentType()).isEqualTo("image/png");
        assertThat(content.contentLength()).isEqualTo(2);
        assertThat(content.content().readAllBytes()).containsExactly(7, 8);
    }

    @Test
    @DisplayName("TOS 没启用时，历史本地头像仍然能读")
    void readsLocalWhenTosDisabled() throws Exception {
        when(tosProvider.getIfAvailable()).thenReturn(null);
        Files.write(tempDir.resolve("legacy.png"), new byte[] {4, 5});

        AvatarContent content = storage.load("legacy.png");

        assertThat(content.contentType()).isEqualTo("image/png");
        assertThat(content.content().readAllBytes()).containsExactly(4, 5);
    }

    @Test
    @DisplayName("TOS 返回空内容 → 当作不存在，继续本地兜底")
    void nullTosContentFallsBack() {
        GetObjectV2Output output = mock(GetObjectV2Output.class);
        when(output.getContent()).thenReturn(null);
        when(tos.getObject(any())).thenReturn(output);

        assertThat(storage.load("missing.png")).isNull();
    }

    @Test
    @DisplayName("TOS 其他错误 → 50303，不吞异常")
    void propagatesTosReadFailure() {
        TosException broken = mock(TosException.class);
        when(broken.getStatusCode()).thenReturn(500);
        when(tos.getObject(any())).thenThrow(broken);

        assertThatThrownBy(() -> storage.load("abc.png"))
                .isInstanceOf(BusinessException.class)
                .extracting(ex -> ((BusinessException) ex).getErrorCode())
                .isEqualTo(ErrorCode.AVATAR_STORAGE_UNAVAILABLE);
    }

    @Test
    @DisplayName("非法文件名不查 TOS，直接当不存在")
    void rejectsUnsafeFilename() {
        assertThat(storage.load("../secret.png")).isNull();
        verifyNoInteractions(tos);
    }

    @Test
    @DisplayName("TOS 和本地都没有 → null（Controller 转 404）")
    void returnsNullWhenMissing() {
        TosException notFound = mock(TosException.class);
        when(notFound.getStatusCode()).thenReturn(404);
        when(tos.getObject(any())).thenThrow(notFound);

        assertThat(storage.load("missing.png")).isNull();
    }
}
