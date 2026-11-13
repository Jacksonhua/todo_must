package com.duotodo.common;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ErrorCodeTest {

    @ParameterizedTest(name = "{0} → HTTP {1}")
    @CsvSource({
            "PARAM_MISSING, 400",
            "PARAM_TOO_LONG, 400",
            "PARAM_INVALID, 400",
            "TOKEN_INVALID, 401",
            "NOT_RELATION_MEMBER, 403",
            "RELATION_NOT_FOUND, 404",
            "GOAL_ALREADY_COMPLETED, 409",
            "NEXT_GOAL_REQUIRED, 422",
            "RATE_LIMITED, 429",
            "INTERNAL_ERROR, 500",
            "WECHAT_API_ERROR, 503"
    })
    @DisplayName("HTTP status 由错误码前三位推出")
    void httpStatusDerivesFromCode(ErrorCode errorCode, int expectedStatus) {
        assertThat(errorCode.httpStatus()).isEqualTo(expectedStatus);
    }

    @Test
    @DisplayName("所有错误码的 HTTP status 都落在合法的 HTTP 状态范围内")
    void allErrorCodesHaveLegalHttpStatus() {
        for (ErrorCode errorCode : ErrorCode.values()) {
            assertThat(errorCode.httpStatus())
                    .as("%s 的 HTTP status 非法", errorCode)
                    .isBetween(100, 599);
        }
    }

    @Test
    @DisplayName("错误码不重复")
    void codesAreUnique() {
        long distinct = java.util.Arrays.stream(ErrorCode.values())
                .map(ErrorCode::getCode)
                .distinct()
                .count();

        assertThat(distinct).isEqualTo(ErrorCode.values().length);
    }
}
