package com.supportplatform.voice.modules.transport;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VoiceTransportEvent {
    public enum Type {
        STARTED,
        AUDIO_CHUNK,
        PCM_CHUNK,
        BARGE_IN,
        DTMF_DIGIT,
        USER_TRANSCRIPT,
        SET_LANGUAGE,
        STOPPED,
        UNKNOWN
    }

    private Type type;
    private String streamSid;
    private String callSid;
    private byte[] audioPayload;
    private String contentType;
    private String dtmfDigit;
    private String transcriptText;
    private String senderHandle;
    private String senderName;
    private String greetingText;
    private String languageCode;
}
