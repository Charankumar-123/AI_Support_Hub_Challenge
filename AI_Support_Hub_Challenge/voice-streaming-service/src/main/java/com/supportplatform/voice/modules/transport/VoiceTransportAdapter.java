package com.supportplatform.voice.modules.transport;

public interface VoiceTransportAdapter {
    String providerKey();
    String audioEncoding();
    int sampleRate();
    VoiceTransportEvent parseInboundFrame(String rawJson);
    String encodeOutboundAudio(String streamSid, byte[] audioBytes);
    String encodeBargeInClear(String streamSid);
}
