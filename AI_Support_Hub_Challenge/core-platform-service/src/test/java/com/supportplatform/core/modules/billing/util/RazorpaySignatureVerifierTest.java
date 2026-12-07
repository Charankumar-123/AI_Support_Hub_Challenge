package com.supportplatform.core.modules.billing.util;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RazorpaySignatureVerifierTest {

    private static final String WEBHOOK_SECRET = "whsec_test_secret_2026";
    private static final String KEY_SECRET = "rzp_key_secret_2026";

    @Test
    void shouldVerifyAuthenticWebhookSignatureAndRejectTamperedPayload() {
        String rawPayload = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_123\",\"amount\":1499900}}}}";
        String validSig = RazorpaySignatureVerifier.computeHmacSha256Hex(rawPayload, WEBHOOK_SECRET);

        assertThat(RazorpaySignatureVerifier.verifyWebhookSignature(rawPayload, validSig, WEBHOOK_SECRET)).isTrue();

        // Tamper amount from 1499900 to 100
        String tamperedPayload = "{\"event\":\"payment.captured\",\"payload\":{\"payment\":{\"entity\":{\"id\":\"pay_123\",\"amount\":100}}}}";
        assertThat(RazorpaySignatureVerifier.verifyWebhookSignature(tamperedPayload, validSig, WEBHOOK_SECRET)).isFalse();
        assertThat(RazorpaySignatureVerifier.verifyWebhookSignature(rawPayload, "deadbeef", WEBHOOK_SECRET)).isFalse();
    }

    @Test
    void shouldVerifyOrderPaymentSignatureAndRejectOrderMismatch() {
        String orderId = "order_P9x812abc";
        String paymentId = "pay_Q1z998xyz";
        String validSig = RazorpaySignatureVerifier.computeHmacSha256Hex(orderId + "|" + paymentId, KEY_SECRET);

        assertThat(RazorpaySignatureVerifier.verifyOrderPaymentSignature(orderId, paymentId, validSig, KEY_SECRET)).isTrue();
        assertThat(RazorpaySignatureVerifier.verifyOrderPaymentSignature("order_other", paymentId, validSig, KEY_SECRET)).isFalse();
    }
}
