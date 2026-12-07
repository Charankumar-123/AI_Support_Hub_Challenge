package com.supportplatform.voice.modules.security;

import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TwilioSignatureVerifierTest {

    @Test
    void acceptsValidTwilioHmacSignatureAndRejectsTamperedPayload() {
        String authToken = "twilio-test-auth-token-12345";
        TwilioSignatureVerifier verifier = new TwilioSignatureVerifier(authToken, true, "https://voice.example.com");

        String url = verifier.resolveCanonicalUrl("/api/v1/voice/public/twilio/incoming", "http://localhost:8084/api/v1/voice/public/twilio/incoming");
        MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
        params.add("To", "+14155550100");
        params.add("From", "+14155550199");
        params.add("CallSid", "CA123456789");

        String validSig = verifier.computeSignature(url, params);
        assertTrue(verifier.verify(url, params, validSig));
        assertFalse(verifier.verify(url, params, validSig + "tampered"));
        assertFalse(verifier.verify(url, params, null));

        // Mutating a parameter invalidates the signature
        params.set("To", "+19999999999");
        assertFalse(verifier.verify(url, params, validSig));
    }

    @Test
    void failsClosedWhenEnforcedWithBlankToken() {
        TwilioSignatureVerifier verifier = new TwilioSignatureVerifier("", true, "");
        assertFalse(verifier.verify("https://voice.example.com/twilio", new LinkedMultiValueMap<>(), "any"));
    }

    @Test
    void skipsVerificationInDevModeWhenNotEnforcedAndNoTokenConfigured() {
        TwilioSignatureVerifier verifier = new TwilioSignatureVerifier("", false, "");
        assertTrue(verifier.verify("http://localhost:8084/twilio", new LinkedMultiValueMap<>(), null));
    }
}
