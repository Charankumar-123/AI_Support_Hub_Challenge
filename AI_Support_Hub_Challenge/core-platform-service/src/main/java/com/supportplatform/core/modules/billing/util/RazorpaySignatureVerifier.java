package com.supportplatform.core.modules.billing.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

/**
 * Cryptographic HMAC-SHA256 Verifier for Razorpay Webhook Payloads and Order-Payment Signatures.
 * Uses constant-time byte array comparison (MessageDigest.isEqual) to prevent timing attacks.
 */
public final class RazorpaySignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";

    private RazorpaySignatureVerifier() {
    }

    public static boolean verifyWebhookSignature(String rawPayload, String providedSignatureHex, String webhookSecret) {
        if (rawPayload == null || providedSignatureHex == null || webhookSecret == null || providedSignatureHex.isBlank()) {
            return false;
        }
        String computedHex = computeHmacSha256Hex(rawPayload, webhookSecret);
        return MessageDigest.isEqual(
                computedHex.toLowerCase().getBytes(StandardCharsets.UTF_8),
                providedSignatureHex.trim().toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }

    public static boolean verifyOrderPaymentSignature(
            String razorpayOrderId,
            String razorpayPaymentId,
            String providedSignatureHex,
            String keySecret) {
        if (razorpayOrderId == null || razorpayPaymentId == null || providedSignatureHex == null || keySecret == null) {
            return false;
        }
        String payload = razorpayOrderId.trim() + "|" + razorpayPaymentId.trim();
        String computedHex = computeHmacSha256Hex(payload, keySecret);
        return MessageDigest.isEqual(
                computedHex.toLowerCase().getBytes(StandardCharsets.UTF_8),
                providedSignatureHex.trim().toLowerCase().getBytes(StandardCharsets.UTF_8)
        );
    }

    public static String computeHmacSha256Hex(String data, String secret) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            SecretKeySpec secretKeySpec = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256);
            mac.init(secretKeySpec);
            byte[] rawHmac = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(rawHmac);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", e);
        }
    }
}
