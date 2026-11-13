package com.duotodo.common;

import lombok.Getter;

/**
 * 业务异常。所有预期内的业务分支都用它表达，由
 * {@link GlobalExceptionHandler} 统一翻译成响应体。
 *
 * <p>它**不是**意外错误，因此不打 error 级别日志。
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
