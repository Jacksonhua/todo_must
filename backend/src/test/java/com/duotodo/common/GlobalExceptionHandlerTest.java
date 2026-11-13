package com.duotodo.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

class GlobalExceptionHandlerTest {

    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new ProbeController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    @DisplayName("业务异常 → 对应的 HTTP status 与错误码")
    void businessException() throws Exception {
        mockMvc.perform(get("/probe/business"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40402))
                .andExpect(jsonPath("$.message").value("目标不存在"));
    }

    @Test
    @DisplayName("业务异常的文案可以被覆盖")
    void businessExceptionWithCustomMessage() throws Exception {
        mockMvc.perform(get("/probe/business-with-message"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("目标 42 不存在"));
    }

    @Test
    @DisplayName("未预期异常 → HTTP 500，且响应体不含堆栈与内部细节")
    void unexpectedException() throws Exception {
        mockMvc.perform(get("/probe/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(50000))
                .andExpect(content().string(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("内部细节不该出现在响应里"))));
    }

    @Test
    @DisplayName("@Valid 缺失字段 → 40001 参数缺失")
    void missingField() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("@Valid 超长字段 → 40002 参数超长")
    void tooLongField() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"abcdef\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40002));
    }

    @Test
    @DisplayName("请求体无法解析 → 40003 参数不合法")
    void unreadableBody() throws Exception {
        mockMvc.perform(post("/probe/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40003));
    }

    @Test
    @DisplayName("路径变量类型不匹配 → 40003 参数不合法")
    void typeMismatch() throws Exception {
        mockMvc.perform(get("/probe/number/not-a-number"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40003));
    }

    @Test
    @DisplayName("响应体永远是 {code, message, data} 结构")
    void responseShape() throws Exception {
        String body = mockMvc.perform(get("/probe/ok"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertThat(body).contains("\"code\":0").contains("\"message\":\"ok\"").contains("\"data\"");
    }

    @RestController
    static class ProbeController {

        @GetMapping("/probe/ok")
        public R<Void> ok() {
            return R.ok();
        }

        @GetMapping("/probe/business")
        public R<Void> business() {
            throw new BusinessException(ErrorCode.GOAL_NOT_FOUND);
        }

        @GetMapping("/probe/business-with-message")
        public R<Void> businessWithMessage() {
            throw new BusinessException(ErrorCode.GOAL_NOT_FOUND, "目标 42 不存在");
        }

        @GetMapping("/probe/boom")
        public R<Void> boom() {
            throw new IllegalStateException("内部细节不该出现在响应里");
        }

        @PostMapping("/probe/validate")
        public R<Void> validate(@Valid @RequestBody ProbeRequest request) {
            return R.ok();
        }

        @GetMapping("/probe/number/{value}")
        public R<Void> number(@PathVariable Long value) {
            return R.ok();
        }
    }

    static class ProbeRequest {

        @NotBlank(message = "不能为空")
        @Size(max = 3, message = "最多 3 个字符")
        private String title;

        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }
    }
}
