package com.supportplatform.voice.modules.speech;

/**
 * Unified live PCM16 speech-to-text session adapter (LSP/DIP).
 * Allows WebSocket-streaming engines (Deepgram) and VAD-buffered REST engines
 * (Local AI4Bharat, Bhashini, Sarvam) to plug identically into VoiceMediaStreamWebSocketHandler.
 */
public interface LiveSttSession {
    boolean isOpen();
    void sendPcmAudio(byte[] pcm16Bytes);
    default void resetTurnBuffer() {}
    void close();
}
