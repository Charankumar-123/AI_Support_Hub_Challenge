package com.supportplatform.voice.modules.speech;

/**
 * Policy interface determining how long to hold before committing a speech_final utterance,
 * separating turn-taking heuristics from Deepgram WebSocket transport I/O (SRP/OCP).
 */
@FunctionalInterface
public interface TurnEndpointingPolicy {
    /**
     * @param accumulatedUtterance Current transcript accumulated for this caller turn.
     * @return 0L to flush immediately, or positive milliseconds to wait for continuation.
     */
    long computeDeferredFlushDelayMs(String accumulatedUtterance);
}
