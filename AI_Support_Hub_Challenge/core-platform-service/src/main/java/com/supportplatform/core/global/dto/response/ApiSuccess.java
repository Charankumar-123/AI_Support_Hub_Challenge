package com.supportplatform.core.global.dto.response;

import org.springframework.http.HttpStatus;

public record ApiSuccess<T>(String message, HttpStatus httpStatus, T data) {
}
