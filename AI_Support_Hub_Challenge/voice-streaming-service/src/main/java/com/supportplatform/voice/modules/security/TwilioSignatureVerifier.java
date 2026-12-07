package com.supportplatform.voice.modules.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Verifies Twilio Webhook requests using the official X-Twilio-Signature HMAC-SHA1 algorithm.
 * Reference: https://www.twilio.com/docs/usage/webhooks/webhooks-security
 */
@Slf4j
@Component
public class TwilioSignatureVerifier {

    private static final String HMAC_SHA1 = "HmacSHA1";

    private final String authToken;
    private final boolean enforceVerification;
    private final String publicHttpBaseUrl;

    public TwilioSignatureVerifier(
            @Value("${platform.voice.twilio.auth-token:}") String authToken,
            @Value("${platform.voice.twilio.verify-signature:false}") boolean enforceVerification,
            @Value("${platform.voice.public-http-base-url:}") String publicHttpBaseUrl) {
        this.authToken = authToken != null ? authToken.trim() : "";
        this.enforceVerification = enforceVerification;
        this.publicHttpBaseUrl = publicHttpBaseUrl != null ? publicHttpBaseUrl.trim() : "";
    }

    public boolean isVerificationRequired() {
        return enforceVerification || !authToken.isEmpty();
    }

    public boolean verify(String requestUrl, MultiValueMap<String, String> formParams, String providedSignature) {
        if (!isVerificationRequired()) {
            log.debug("Twilio webhook signature verification skipped (dev mode: no auth-token configured).");
            return true;
        }
        if (authToken.isEmpty()) {
            log.warn("Twilio signature verification is enforced, but platform.voice.twilio.auth-token is blank.");
            return false;
        }
        if (providedSignature == null || providedSignature.isBlank() || requestUrl == null || requestUrl.isBlank()) {
            return false;
        }

        String expected = computeSignature(requestUrl, formParams);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                providedSignature.trim().getBytes(StandardCharsets.UTF_8)
        );
    }

    public String resolveCanonicalUrl(String pathAndQuery, String fallbackRequestUrl) {
        if (!publicHttpBaseUrl.isEmpty() && pathAndQuery != null && !pathAndQuery.isBlank()) {
            String base = publicHttpBaseUrl.endsWith("/")
                    ? publicHttpBaseUrl.substring(0, publicHttpBaseUrl.length() - 1)
                    : publicHttpBaseUrl;
            return base + (pathAndQuery.startsWith("/") ? pathAndQuery : "/" + pathAndQuery);
        }
        return fallbackRequestUrl;
    }

    public String computeSignature(String url, MultiValueMap<String, String> formParams) {
        StringBuilder data = new StringBuilder(url);
        if (formParams != null && !formParams.isEmpty()) {
            TreeMap<String, String> sorted = new TreeMap<>();
            for (Map.Entry<String, List<String>> entry : formParams.entrySet()) {
                String value = (entry.getValue() != null && !entry.getValue().isEmpty() && entry.getValue().get(0) != null)
                        ? entry.getValue().get(0)
                        : "";
                sorted.put(entry.getKey(), value);
            }
            for (Map.Entry<String, String> entry : sorted.entrySet()) {
                data.append(entry.getKey()).append(entry.getValue());
            }
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA1);
            mac.init(new SecretKeySpec(authToken.getBytes(StandardCharsets.UTF_8), HMAC_SHA1));
            byte[] rawHmac = mac.doFinal(data.toString().getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(rawHmac);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to compute Twilio HMAC-SHA1 signature", ex);
        }
    }
}
