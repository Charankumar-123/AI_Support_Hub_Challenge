package com.supportplatform.voice.modules.speech;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptiveTurnEndpointingPolicyTest {

    private final AdaptiveTurnEndpointingPolicy policy = new AdaptiveTurnEndpointingPolicy();

    @Test
    void commitsImmediatelyForShortConfirmationsAndCompleteQuestions() {
        assertThat(policy.computeDeferredFlushDelayMs("Yes")).isZero();
        assertThat(policy.computeDeferredFlushDelayMs("Okay thanks.")).isZero();
        assertThat(policy.computeDeferredFlushDelayMs("What are your business hours?")).isZero();
    }

    @Test
    void holdsPatientlyWhenCallerPausesOnHesitationOrConnector() {
        assertThat(policy.computeDeferredFlushDelayMs("I wanted to ask about")).isEqualTo(1200L);
        assertThat(policy.computeDeferredFlushDelayMs("Wait, um")).isEqualTo(1200L);
        assertThat(policy.computeDeferredFlushDelayMs("Can you check my account and")).isEqualTo(1200L);
    }

    @Test
    void appliesBriefGraceWindowForAmbiguousShortFragments() {
        assertThat(policy.computeDeferredFlushDelayMs("Booking reference")).isEqualTo(300L);
    }
}
