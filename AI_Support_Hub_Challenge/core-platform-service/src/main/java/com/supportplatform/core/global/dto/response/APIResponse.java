package com.supportplatform.core.global.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Unified API Response Envelope ({ status, message, httpStatus, data, success, timestampUtc }).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class APIResponse<T> {
    private String status;
    private boolean success;
    private String message;
    private int httpStatus;
    private T data;
    private String timestampUtc;

    public static <T> APIResponse<T> ok(String message, int httpStatus, T data) {
        return APIResponse.<T>builder()
                .status("SUCCESS")
                .success(true)
                .message(message)
                .httpStatus(httpStatus)
                .data(data)
                .timestampUtc(Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
                .build();
    }

    public static <T> APIResponse<T> error(String message, int httpStatus) {
        return APIResponse.<T>builder()
                .status("ERROR")
                .success(false)
                .message(message)
                .httpStatus(httpStatus)
                .data(null)
                .timestampUtc(Instant.now().truncatedTo(ChronoUnit.SECONDS).toString())
                .build();
    }
}
