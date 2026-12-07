package com.supportplatform.ai.global.exception;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;

class AiGlobalExceptionHandlerTest {

    @Test
    void returnsUnifiedSafeErrorEnvelopeWithTraceId() {
        MDC.put("traceId", "trace-ai-123");
        try {
            AiGlobalExceptionHandler handler = new AiGlobalExceptionHandler();

            var forbidden = handler.handleAccessDenied(new AccessDeniedException("denied"));
            assertThat(forbidden.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThat(forbidden.getBody()).containsEntry("status", "ERROR");
            assertThat(forbidden.getBody()).containsEntry("success", false);
            assertThat(forbidden.getBody()).containsEntry("traceId", "trace-ai-123");

            var notFound = handler.handleResponseStatus(new ResponseStatusException(HttpStatus.NOT_FOUND, "Doc not found"));
            assertThat(notFound.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(notFound.getBody()).containsEntry("message", "Doc not found");

            var internal = handler.handleUnexpected(new RuntimeException("sensitive SQL detail"));
            assertThat(internal.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
            assertThat(String.valueOf(internal.getBody().get("message"))).doesNotContain("sensitive SQL detail");
        } finally {
            MDC.clear();
        }
    }
}
