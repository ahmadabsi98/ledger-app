package com.example.ledger.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResult<T>(
        boolean success,
        String message,
        T data,
        Map<String, String> errors,
        Instant timestamp) {

    public static <T> ApiResult<T> ok(String message, T data) {
        return new ApiResult<>(true, message, data, null, Instant.now());
    }

    public static <T> ApiResult<T> ok(String message) {
        return new ApiResult<>(true, message, null, null, Instant.now());
    }

    public static <T> ApiResult<T> error(String message) {
        return new ApiResult<>(false, message, null, null, Instant.now());
    }

    public static <T> ApiResult<T> error(String message, Map<String, String> errors) {
        return new ApiResult<>(false, message, null, errors, Instant.now());
    }
}
