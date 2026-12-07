package com.supportplatform.core.modules.billing.controller;

import com.supportplatform.core.global.dto.response.APIResponse;
import com.supportplatform.core.global.dto.response.ApiSuccess;
import com.supportplatform.core.global.dto.response.Response;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.dto.request.MeterVoiceCallRequestDto;
import com.supportplatform.core.modules.billing.dto.response.MeterVoiceCallResponseDto;
import com.supportplatform.core.modules.billing.service.VoiceCreditMeteringService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal service-to-service billing metering endpoint called by voice-streaming-service
 * upon voice call termination. Protected via shared internal zero-trust secret.
 */
@RestController
@RequestMapping("/api/v1/billing/internal")
@RequiredArgsConstructor
public class VoiceCreditMeteringController {

    private final VoiceCreditMeteringService voiceCreditMeteringService;

    @Value("${platform.security.gateway-shared-secret}")
    private String internalSharedSecret;

    @PostMapping("/meter-voice-call")
    public ResponseEntity<APIResponse<MeterVoiceCallResponseDto>> meterVoiceCall(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String providedSecret,
            @Valid @RequestBody MeterVoiceCallRequestDto request) {
        if (providedSecret == null || !providedSecret.equals(internalSharedSecret)) {
            throw new ApiException("Unauthorized internal billing call.", HttpStatus.FORBIDDEN);
        }
        MeterVoiceCallResponseDto result = voiceCreditMeteringService.meterVoiceCall(request);
        return ResponseEntity.ok(Response.ok(new ApiSuccess<>("Voice call metered.", HttpStatus.OK, result)));
    }
}
