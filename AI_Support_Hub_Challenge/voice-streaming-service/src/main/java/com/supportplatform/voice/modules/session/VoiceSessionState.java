package com.supportplatform.voice.modules.session;

public enum VoiceSessionState {
    CONNECTING,
    GREETING,
    LISTENING,
    THINKING,
    SPEAKING,
    DTMF_AUTH_PENDING,
    ENDED
}
