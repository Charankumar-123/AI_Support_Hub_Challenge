package com.supportplatform.voice.modules.session;

import lombok.Builder;
import lombok.Data;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Data
@Builder
public class VoiceSessionContext {
    private String callSessionId;
    private String streamSid;
    private String tenantKey;
    private String provider;
    private String conversationId;
    private String senderHandle;
    private String senderName;
    private VoiceSessionState state;
    private Instant connectedAt;
    private Instant endedAt;
    private StringBuilder dtmfBuffer;
    private boolean customerVerified;
    private boolean metered;
    private String lastSpokenPrefix;
    private boolean interruptedMidTurn;
    private int turnCount;
    @Builder.Default
    private int lastFillerTurnIndex = -10;
    @Builder.Default
    private String preferredLanguage = "en";
    @Builder.Default
    private List<Map<String, String>> recentHistory = new ArrayList<>();

    public long connectedSeconds() {
        if (connectedAt == null) {
            return 0L;
        }
        Instant end = endedAt != null ? endedAt : Instant.now();
        return Math.max(0L, Duration.between(connectedAt, end).getSeconds());
    }
}
