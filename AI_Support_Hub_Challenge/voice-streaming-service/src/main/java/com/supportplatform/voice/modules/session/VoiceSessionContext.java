package com.supportplatform.voice.modules.session;

import lombok.Builder;
import lombok.Data;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;

@Data
@Builder
public class VoiceSessionContext {
    private String callSessionId;
    private String streamSid;
    private String tenantKey;
    private String provider;
    private String conversationId;
    private String ticketNumber;
    private String trackingToken;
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
    private String ownershipState = "AI_ACTIVE";
    private String activeAgentName;
    @Builder.Default
    private String transportAudioEncoding = "linear16";
    @Builder.Default
    private int transportSampleRate = 16000;
    @Builder.Default
    private boolean browserSession = true;
    private transient AtomicLong turnGenerationRef;
    private transient Consumer<String> outboundFrameEmitter;
    private transient Function<byte[], String> outboundAudioEncoder;
    @Builder.Default
    private List<Map<String, String>> recentHistory = new ArrayList<>();
    @Builder.Default
    private AtomicReference<CompletableFuture<Void>> pendingPersistRef =
            new AtomicReference<>(CompletableFuture.completedFuture(null));

    public long connectedSeconds() {
        if (connectedAt == null) {
            return 0L;
        }
        Instant end = endedAt != null ? endedAt : Instant.now();
        return Math.max(0L, Duration.between(connectedAt, end).getSeconds());
    }
}
