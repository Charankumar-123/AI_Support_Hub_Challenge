package com.supportplatform.core.global.dto.response;

public final class Response {

    private Response() {
    }

    public static <T> APIResponse<T> ok(ApiSuccess<T> success) {
        return APIResponse.ok(success.message(), success.httpStatus().value(), success.data());
    }
}
