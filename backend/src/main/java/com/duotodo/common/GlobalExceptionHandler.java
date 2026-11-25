package com.duotodo.common;

import jakarta.validation.ConstraintViolationException;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 全局异常出口。**所有**接口的异常都从这里变成统一响应体，
 * Controller 里不写 try-catch。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常：预期内的分支，只记 warn，不打 error。
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<R<Void>> handleBusiness(BusinessException ex) {
        ErrorCode errorCode = ex.getErrorCode();
        log.warn("业务异常 code={} message={}", errorCode.getCode(), ex.getMessage());
        return respond(errorCode, ex.getMessage());
    }

    /**
     * {@code @Valid} 校验失败。区分"缺失"与"超长"，让调用方知道该怎么改。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<R<Void>> handleInvalidArgument(MethodArgumentNotValidException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        if (fieldError == null) {
            return respond(ErrorCode.PARAM_INVALID, "参数校验失败");
        }
        ErrorCode errorCode = isLengthViolation(fieldError) ? ErrorCode.PARAM_TOO_LONG : ErrorCode.PARAM_MISSING;
        // 只回显字段名与约束说明，绝不回显用户输入的原文
        return respond(errorCode, fieldError.getField() + " " + fieldError.getDefaultMessage());
    }

    /**
     * 方法参数上的约束校验失败（如 {@code @RequestParam} 上的 {@code @Min}）。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<R<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        String detail = ex.getConstraintViolations().stream()
                .map(violation -> violation.getPropertyPath() + " " + violation.getMessage())
                .collect(Collectors.joining("; "));
        return respond(ErrorCode.PARAM_INVALID, detail);
    }

    /**
     * 请求体无法解析、参数类型不匹配。
     */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<R<Void>> handleUnreadable(Exception ex) {
        return respond(ErrorCode.PARAM_INVALID, "请求体或参数类型不正确");
    }

    /**
     * 静态资源（头像）不存在。
     *
     * <p>不接住的话会落到兜底分支变成 500 —— 一个被删掉的头像不该看起来像服务端崩了。
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<R<Void>> handleNoResource(NoResourceFoundException ex) {
        return respond(ErrorCode.RESOURCE_NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND.getDefaultMessage());
    }

    /**
     * 兜底：未预期的异常。**不把堆栈或框架内部信息返回给客户端。**
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleUnexpected(Exception ex) {
        log.error("未处理的异常", ex);
        return respond(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.getDefaultMessage());
    }

    private boolean isLengthViolation(FieldError fieldError) {
        return fieldError.getCode() != null && fieldError.getCode().startsWith("Size");
    }

    private ResponseEntity<R<Void>> respond(ErrorCode errorCode, String message) {
        return ResponseEntity.status(errorCode.httpStatus()).body(R.error(errorCode, message));
    }
}
