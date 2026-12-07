package com.supportplatform.voice.modules.api;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;

class VoiceGlobalExceptionHandlerTest {

    @Test
    void returnsUnifiedSafeErrorEnvelopeForUnexpectedErrors() {
        VoiceGlobalExceptionHandler handler = new VoiceGlobalExceptionHandler();

        var badReq = handler.handleIllegalArgument(new IllegalArgumentException("Invalid tenantKey"));
        assertThat(badReq.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(badReq.getBody()).containsEntry("status", "ERROR");
        assertThat(badReq.getBody()).containsEntry("message", "Invalid tenantKey");

        var internal = handler.handleUnexpected(new RuntimeException("internal secret leak"));
        assertThat(internal.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(String.valueOf(internal.getBody().get("message"))).doesNotContain("internal secret leak");
    }
}
