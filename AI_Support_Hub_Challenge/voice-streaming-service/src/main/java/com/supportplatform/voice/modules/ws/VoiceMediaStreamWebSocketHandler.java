package com.supportplatform.voice.modules.ws;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.voice.modules.session.VoiceSessionContext;
import com.supportplatform.voice.modules.session.VoiceSessionState;
import com.supportplatform.voice.modules.session.VoiceSessionStateMachine;
import com.supportplatform.voice.modules.speech.DeepgramLiveSttClient;
import com.supportplatform.voice.modules.speech.LiveSttSession;
import com.supportplatform.voice.modules.speech.SpeechToTextStrategy;
import com.supportplatform.voice.modules.speech.SttProviderFactory;
import com.supportplatform.voice.modules.speech.TextToSpeechStrategy;
import com.supportplatform.voice.modules.speech.ThinkingFillerService;
import com.supportplatform.voice.modules.speech.TtsProviderFactory;
import com.supportplatform.voice.modules.speech.TurnEndpointingPolicy;
import com.supportplatform.voice.modules.speech.VadUtteranceSttClient;
import com.supportplatform.voice.modules.speech.normalizer.SpokenTextNormalizer;
import com.supportplatform.voice.modules.transport.VoiceTransportAdapter;
import com.supportplatform.voice.modules.transport.VoiceTransportAdapterFactory;
import com.supportplatform.voice.modules.transport.VoiceTransportEvent;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketMessage;
import org.springframework.web.reactive.socket.WebSocketSession;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.core.scheduler.Schedulers;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Full-Duplex Streaming Voice WebSocket Handler:
 *   Browser PCM16 16kHz -> Deepgram Live WebSocket STT (~300ms endpointing)
 *     -> Direct Streaming LLM (ai-rag-policy-service /orchestrate-stream)
 *     -> Immediate Sentence-Level Deepgram Aura-2 TTS -> Browser Audio Queue
 *     + Instant Voice Barge-In cancellation + Async DB Persistence.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VoiceMediaStreamWebSocketHandler implements WebSocketHandler {

    private final VoiceTransportAdapterFactory adapterFactory;
    private final VoiceSessionStateMachine stateMachine;
    private final SttProviderFactory sttProviderFactory;
    private final TtsProviderFactory ttsProviderFactory;
    private final SpokenTextNormalizer spokenTextNormalizer;
    private final ThinkingFillerService thinkingFillerService;
    private final TurnEndpointingPolicy turnEndpointingPolicy;
    private final ObjectMapper objectMapper;

    @Value("${platform.voice.deepgram.api-key:}")
    private String deepgramApiKey;

    @Value("${platform.voice.deepgram.stt-model:nova-2}")
    private String deepgramSttModel;

    // Shared pooled HttpClient & daemon scheduler across all concurrent voice calls (prevents thread/socket leaks)
    private final HttpClient sharedDeepgramHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build();
    private final ScheduledExecutorService sharedDeepgramScheduler = Executors.newScheduledThreadPool(2, r -> {
        Thread t = new Thread(r, "deepgram-stt-scheduler");
        t.setDaemon(true);
        return t;
    });

    @PreDestroy
    public void shutdownSharedDeepgramPool() {
        sharedDeepgramScheduler.shutdownNow();
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        String[] parts = extractProviderAndTenant(session.getHandshakeInfo().getUri());
        VoiceSessionContext ctx = stateMachine.startSession(session.getId(), parts[1], parts[0]);
        VoiceTransportAdapter adapter = adapterFactory.resolve(ctx.getProvider());
        boolean isBrowser = "BROWSER".equalsIgnoreCase(ctx.getProvider());

        Sinks.Many<String> outboundSink = Sinks.many().unicast().onBackpressureBuffer();
        AtomicLong turnGeneration = new AtomicLong(0);
        AtomicReference<LiveSttSession> liveSttRef = new AtomicReference<>();

        ctx.setBrowserSession(isBrowser);
        ctx.setTransportAudioEncoding(adapter.audioEncoding());
        ctx.setTransportSampleRate(adapter.sampleRate());
        ctx.setTurnGenerationRef(turnGeneration);
        ctx.setOutboundFrameEmitter(outboundSink::tryEmitNext);
        ctx.setOutboundAudioEncoder(audioBytes -> adapter.encodeOutboundAudio(ctx.getStreamSid(), audioBytes));

        Mono<Void> inbound = session.receive()
                .map(WebSocketMessage::getPayloadAsText)
                .publishOn(Schedulers.boundedElastic())
                .doOnNext(payload -> handleInbound(
                        session.getId(), ctx, adapter, isBrowser, outboundSink, turnGeneration, liveSttRef, payload))
                .doFinally(sig -> {
                    LiveSttSession stt = liveSttRef.getAndSet(null);
                    if (stt != null) stt.close();
                    stateMachine.endAndMeterSession(session.getId());
                    outboundSink.tryEmitComplete();
                })
                .then();

        Mono<Void> outbound = session.send(outboundSink.asFlux().map(session::textMessage));
        return Mono.zip(inbound, outbound).then();
    }

    private void handleInbound(
            String wsSessionId,
            VoiceSessionContext ctx,
            VoiceTransportAdapter adapter,
            boolean isBrowser,
            Sinks.Many<String> sink,
            AtomicLong turnGeneration,
            AtomicReference<LiveSttSession> liveSttRef,
            String payload) {
        VoiceTransportEvent event = adapter.parseInboundFrame(payload);

        switch (event.getType()) {
            case STARTED -> {
                ctx.setStreamSid(event.getStreamSid());
                if (event.getSenderHandle() != null && !event.getSenderHandle().isBlank()) {
                    ctx.setSenderHandle(event.getSenderHandle());
                }
                if (event.getSenderName() != null && !event.getSenderName().isBlank()) {
                    ctx.setSenderName(event.getSenderName());
                }
                if (event.getLanguageCode() != null && !event.getLanguageCode().isBlank()) {
                    ctx.setPreferredLanguage(event.getLanguageCode().trim());
                }
                ctx.setState(VoiceSessionState.LISTENING);

                // Open live STT session via SttProviderFactory (Deepgram WS for English, VAD-buffered Indic for AI4Bharat/Sarvam/Bhashini)
                if (isBrowser) {
                    LiveSttSession liveStt = openLiveSttSession(ctx, adapter, true, sink, turnGeneration, liveSttRef);
                    if (liveStt != null && liveStt.isOpen()) {
                        liveSttRef.set(liveStt);
                    }
                }

                if (isBrowser) {
                    String rawGreeting = (event.getGreetingText() != null && !event.getGreetingText().isBlank())
                            ? event.getGreetingText()
                            : "Hello! Welcome to E-Desk Support. How can I help you today?";
                    String greeting = resolveLocalizedGreeting(rawGreeting, ctx.getPreferredLanguage());
                    long gen = turnGeneration.incrementAndGet();
                    CompletableFuture.runAsync(() -> emitGreeting(ctx, adapter, sink, turnGeneration, gen, greeting));
                }
            }
            case SET_LANGUAGE -> {
                if (event.getLanguageCode() != null && !event.getLanguageCode().isBlank()) {
                    switchSessionLanguage(ctx, adapter, isBrowser, sink, turnGeneration, liveSttRef,
                            event.getLanguageCode().trim());
                }
            }
            case PCM_CHUNK -> {
                LiveSttSession liveStt = liveSttRef.get();
                if (liveStt != null && liveStt.isOpen() && event.getAudioPayload() != null) {
                    if (ctx.getState() == VoiceSessionState.LISTENING) {
                        liveStt.sendPcmAudio(event.getAudioPayload());
                    } else {
                        // Drop trailing echo/noise while STT or AI response is in-flight
                        liveStt.resetTurnBuffer();
                    }
                }
            }
            case BARGE_IN -> {
                // Instantly invalidate any in-flight LLM/TTS sentences and preserve spoken prefix for next turn context
                turnGeneration.incrementAndGet();
                if (ctx.getState() == VoiceSessionState.SPEAKING && ctx.getLastSpokenPrefix() != null && !ctx.getLastSpokenPrefix().isBlank()) {
                    ctx.setInterruptedMidTurn(true);
                }
                LiveSttSession currentStt = liveSttRef.get();
                if (currentStt != null) {
                    currentStt.resetTurnBuffer();
                }
                ctx.setState(VoiceSessionState.LISTENING);
                if (!isBrowser) {
                    sink.tryEmitNext(adapter.encodeBargeInClear(ctx.getStreamSid()));
                }
            }
            case AUDIO_CHUNK -> {
                SpeechToTextStrategy sttStrategy = sttProviderFactory.resolveForLanguage(ctx.getPreferredLanguage());
                if (event.getAudioPayload() != null && event.getAudioPayload().length > 0
                        && sttStrategy != null && sttStrategy.isConfigured()) {
                    String contentType = (event.getContentType() != null && !event.getContentType().isBlank())
                            ? event.getContentType()
                            : ("mulaw".equals(adapter.audioEncoding()) ? "audio/mulaw" : "audio/webm");
                    String transcript = sttStrategy.transcribeAudio(
                            event.getAudioPayload(), contentType, ctx.getPreferredLanguage());
                    if (!transcript.isBlank()) {
                        if (isBrowser) {
                            sink.tryEmitNext(safeJson(Map.of("event", "user_transcript", "text", transcript)));
                        }
                        long gen = turnGeneration.incrementAndGet();
                        runStreamingLlmToTtsTurn(ctx, adapter, isBrowser, sink, turnGeneration, liveSttRef, gen, transcript);
                    } else if (isBrowser) {
                        sink.tryEmitNext(safeJson(Map.of("event", "no_speech")));
                    }
                }
            }
            case USER_TRANSCRIPT -> {
                long gen = turnGeneration.incrementAndGet();
                runStreamingLlmToTtsTurn(ctx, adapter, isBrowser, sink, turnGeneration, liveSttRef, gen, event.getTranscriptText());
            }
            case DTMF_DIGIT -> {
                var outcome = stateMachine.appendDtmfDigit(ctx, event.getDtmfDigit());
                if (outcome == VoiceSessionStateMachine.DtmfVerificationOutcome.VERIFIED) {
                    long gen = turnGeneration.incrementAndGet();
                    emitGreeting(ctx, adapter, sink, turnGeneration, gen, "Thank you. Your verification code is confirmed.");
                } else if (outcome == VoiceSessionStateMachine.DtmfVerificationOutcome.INVALID_OR_EXPIRED) {
                    long gen = turnGeneration.incrementAndGet();
                    emitGreeting(ctx, adapter, sink, turnGeneration, gen,
                            "That verification code was invalid or expired. Please request a new code and try again.");
                }
            }
            case STOPPED -> {
                LiveSttSession stt = liveSttRef.getAndSet(null);
                if (stt != null) stt.close();
                Map<String, Object> metering = stateMachine.endAndMeterSession(wsSessionId);
                if (isBrowser) {
                    Map<String, Object> endFrame = new LinkedHashMap<>();
                    endFrame.put("event", "call_ended");
                    endFrame.putAll(metering);
                    sink.tryEmitNext(safeJson(endFrame));
                }
            }
            default -> {
            }
        }
    }

    private LiveSttSession openLiveSttSession(
            VoiceSessionContext ctx,
            VoiceTransportAdapter adapter,
            boolean isBrowser,
            Sinks.Many<String> sink,
            AtomicLong turnGeneration,
            AtomicReference<LiveSttSession> liveSttRef) {
        String lang = ctx.getPreferredLanguage() != null ? ctx.getPreferredLanguage() : "en";
        SpeechToTextStrategy resolved = sttProviderFactory.resolveForLanguage(lang);
        if (resolved == null || !resolved.isConfigured()) {
            return null;
        }
        if ("DEEPGRAM".equalsIgnoreCase(resolved.providerName()) && deepgramApiKey != null && !deepgramApiKey.isBlank()) {
            return new DeepgramLiveSttClient(
                    objectMapper,
                    sharedDeepgramHttpClient,
                    sharedDeepgramScheduler,
                    turnEndpointingPolicy,
                    deepgramApiKey.trim(),
                    deepgramSttModel,
                    interim -> sink.tryEmitNext(safeJson(Map.of("event", "interim_transcript", "text", interim))),
                    finalUtterance -> {
                        log.info("Deepgram Live STT speech_final: \"{}\"", finalUtterance);
                        sink.tryEmitNext(safeJson(Map.of("event", "user_transcript", "text", finalUtterance)));
                        long gen = turnGeneration.incrementAndGet();
                        CompletableFuture.runAsync(() ->
                                runStreamingLlmToTtsTurn(ctx, adapter, isBrowser, sink, turnGeneration, liveSttRef, gen, finalUtterance));
                    }
            );
        }
        log.info("Opening VAD utterance STT session via {} for language={}", resolved.providerName(), lang);
        return new VadUtteranceSttClient(
                sttProviderFactory,
                ctx::getPreferredLanguage,
                finalUtterance -> {
                    log.info("{} STT utterance ({}): \"{}\"", resolved.providerName(), ctx.getPreferredLanguage(), finalUtterance);
                    ctx.setState(VoiceSessionState.THINKING);
                    sink.tryEmitNext(safeJson(Map.of("event", "user_transcript", "text", finalUtterance)));
                    long gen = turnGeneration.incrementAndGet();
                    CompletableFuture.runAsync(() ->
                            runStreamingLlmToTtsTurn(ctx, adapter, isBrowser, sink, turnGeneration, liveSttRef, gen, finalUtterance));
                });
    }

    private void emitGreeting(
            VoiceSessionContext ctx,
            VoiceTransportAdapter adapter,
            Sinks.Many<String> sink,
            AtomicLong turnGeneration,
            long myGen,
            String greetingText) {
        if (turnGeneration.get() != myGen) return;
        String lang = ctx.getPreferredLanguage() != null ? ctx.getPreferredLanguage() : "en";
        TextToSpeechStrategy resolvedTts = ttsProviderFactory.resolveForLanguage(lang);
        boolean ttsReady = resolvedTts != null && resolvedTts.isConfigured();
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("event", "greeting");
        meta.put("text", greetingText);
        meta.put("callSessionId", ctx.getCallSessionId());
        meta.put("hasAudio", ttsReady);
        meta.put("ttsProvider", ttsReady ? resolvedTts.providerName() : "BROWSER_FALLBACK");
        sink.tryEmitNext(safeJson(meta));

        if (ttsReady && turnGeneration.get() == myGen) {
            byte[] audio = ttsProviderFactory.synthesizeWithFailover(
                    greetingText, adapter.audioEncoding(), adapter.sampleRate(), lang);
            if (audio.length > 0 && turnGeneration.get() == myGen) {
                sink.tryEmitNext(safeJson(Map.of(
                        "event", "audio_chunk",
                        "index", 0,
                        "isFinalChunk", true,
                        "encoding", adapter.audioEncoding(),
                        "payload", Base64.getEncoder().encodeToString(audio)
                )));
            }
        }
        ctx.setState(VoiceSessionState.LISTENING);
    }

    private String resolveLocalizedGreeting(String defaultEnglishGreeting, String languageCode) {
        if (languageCode == null || languageCode.isBlank()) {
            return defaultEnglishGreeting;
        }
        String base = languageCode.trim().toLowerCase().split("-")[0];
        return switch (base) {
            case "ta" -> "வணக்கம்! உங்களுக்கு எப்படி உதவலாம்?";
            case "hi" -> "नमस्ते! बताइए, मैं आपकी क्या मदद कर सकती हूँ?";
            case "te" -> "నమస్కారం! మీకు నేను ఎలా సహాయం చేయగలను?";
            case "kn" -> "ನಮಸ್ಕಾರ! ನಿಮಗೆ ಹೇಗೆ ಸಹಾಯ ಮಾಡಲಿ?";
            case "ml" -> "നമസ്കാരം! എനിക്ക് എങ്ങനെ സഹായിക്കാം?";
            case "mr" -> "नमस्कार! मी तुमची कशी मदत करू शकते?";
            case "bn" -> "নমস্কার! আমি আপনাকে কীভাবে সাহায্য করতে পারি?";
            case "gu" -> "નમસ્તે! હું તમને કેવી રીતે મદદ કરી શકું?";
            default -> defaultEnglishGreeting;
        };
    }

    private void switchSessionLanguage(
            VoiceSessionContext ctx,
            VoiceTransportAdapter adapter,
            boolean isBrowser,
            Sinks.Many<String> sink,
            AtomicLong turnGeneration,
            AtomicReference<LiveSttSession> liveSttRef,
            String newLang) {
        if (newLang == null || newLang.isBlank() || newLang.equalsIgnoreCase(ctx.getPreferredLanguage())) {
            return;
        }
        ctx.setPreferredLanguage(newLang);
        log.info("Switched live voice session {} language to {}", ctx.getCallSessionId(), newLang);
        if (isBrowser) {
            LiveSttSession next = openLiveSttSession(ctx, adapter, true, sink, turnGeneration, liveSttRef);
            if (next != null && next.isOpen()) {
                LiveSttSession prev = liveSttRef.getAndSet(next);
                if (prev != null) prev.close();
            }
            sink.tryEmitNext(safeJson(Map.of("event", "language_updated", "language", newLang)));
        }
    }

    private String detectExplicitLanguageSwitch(String text) {
        if (text == null || text.isBlank()) return null;
        String lower = text.toLowerCase();
        boolean cue = lower.contains("speak ") || lower.contains("talk ") || lower.contains("switch ")
                || lower.contains("reply ") || lower.contains("respond ") || lower.contains("in ");
        if (!cue) return null;
        if (lower.contains("telugu")) return "te-IN";
        if (lower.contains("hindi")) return "hi-IN";
        if (lower.contains("tamil")) return "ta-IN";
        if (lower.contains("kannada")) return "kn-IN";
        if (lower.contains("malayalam")) return "ml-IN";
        if (lower.contains("marathi")) return "mr-IN";
        if (lower.contains("bengali") || lower.contains("bangla")) return "bn-IN";
        if (lower.contains("gujarati")) return "gu-IN";
        if (lower.contains("punjabi")) return "pa-IN";
        if (lower.contains("english") && (lower.contains("switch to english")
                || lower.contains("speak english") || lower.contains("in english"))) {
            return "en";
        }
        return null;
    }

    private void runStreamingLlmToTtsTurn(
            VoiceSessionContext ctx,
            VoiceTransportAdapter adapter,
            boolean isBrowser,
            Sinks.Many<String> sink,
            AtomicLong turnGeneration,
            AtomicReference<LiveSttSession> liveSttRef,
            long myGen,
            String transcriptText) {
        if ("HUMAN_ACTIVE".equalsIgnoreCase(ctx.getOwnershipState())) {
            stateMachine.forwardCustomerSpeechOnlyDuringHumanTakeover(ctx, transcriptText);
            if (isBrowser && ctx.getConversationId() != null) {
                sink.tryEmitNext(safeJson(Map.of(
                        "event", "ownership_changed",
                        "ownershipState", "HUMAN_ACTIVE",
                        "activeAgentName", ctx.getActiveAgentName() != null ? ctx.getActiveAgentName() : "Support Specialist",
                        "conversationId", ctx.getConversationId()
                )));
            }
            return;
        }
        String switchedLang = detectExplicitLanguageSwitch(transcriptText);
        if (switchedLang != null) {
            switchSessionLanguage(ctx, adapter, isBrowser, sink, turnGeneration, liveSttRef, switchedLang);
        }
        AtomicInteger chunkIdx = new AtomicInteger(0);
        String lang = ctx.getPreferredLanguage() != null ? ctx.getPreferredLanguage() : "en";
        boolean ttsReady = ttsProviderFactory.hasAnyConfiguredProvider();

        if (isBrowser) {
            sink.tryEmitNext(safeJson(Map.of("event", "thinking")));
        }

        int currentTurn = ctx.getTurnCount() + 1;
        ctx.setTurnCount(currentTurn);
        boolean isShortAck = transcriptText != null && transcriptText.trim().split("\\s+").length <= 2;
        boolean fillerAllowed = !isShortAck && (currentTurn - ctx.getLastFillerTurnIndex() >= 2);

        AtomicBoolean firstSentenceArrived = new AtomicBoolean(false);
        ScheduledFuture<?> fillerTask = fillerAllowed ? thinkingFillerService.scheduleFillerIfSlow(
                sharedDeepgramScheduler,
                () -> turnGeneration.get() == myGen,
                firstSentenceArrived,
                adapter.audioEncoding(),
                adapter.sampleRate(),
                lang,
                fillerAudio -> {
                    ctx.setLastFillerTurnIndex(currentTurn);
                    if (isBrowser) {
                        sink.tryEmitNext(safeJson(Map.of(
                                "event", "audio_chunk",
                                "index", -1,
                                "isFinalChunk", false,
                                "isFiller", true,
                                "encoding", adapter.audioEncoding(),
                                "payload", Base64.getEncoder().encodeToString(fillerAudio)
                        )));
                    } else {
                        sink.tryEmitNext(adapter.encodeOutboundAudio(ctx.getStreamSid(), fillerAudio));
                    }
                }) : null;

        VoiceSessionStateMachine.VoiceTurnOutcome outcome;
        try {
            outcome = stateMachine.streamTurnDirectlyFromAi(
                    ctx, transcriptText, sentence -> {
                        if (turnGeneration.get() != myGen) return;
                        String spokenSentence = spokenTextNormalizer.normalizeForSpeech(sentence, lang);
                        if (spokenSentence.isEmpty()) return;

                        if (firstSentenceArrived.compareAndSet(false, true) && fillerTask != null) {
                            fillerTask.cancel(false);
                        }
                        String prevPrefix = ctx.getLastSpokenPrefix();
                        ctx.setLastSpokenPrefix(prevPrefix == null || prevPrefix.isBlank()
                                ? spokenSentence
                                : (prevPrefix + " " + spokenSentence));
                        int idx = chunkIdx.getAndIncrement();
                        if (isBrowser) {
                            sink.tryEmitNext(safeJson(Map.of(
                                    "event", "ai_sentence",
                                    "index", idx,
                                    "text", spokenSentence,
                                    "hasAudio", ttsReady
                            )));
                        }
                        if (ttsReady && turnGeneration.get() == myGen) {
                            byte[] audio = ttsProviderFactory.synthesizeWithFailover(
                                    spokenSentence, adapter.audioEncoding(), adapter.sampleRate(), lang);
                            if (audio.length > 0 && turnGeneration.get() == myGen) {
                                if (isBrowser) {
                                    sink.tryEmitNext(safeJson(Map.of(
                                            "event", "audio_chunk",
                                            "index", idx,
                                            "isFinalChunk", false,
                                            "encoding", adapter.audioEncoding(),
                                            "payload", Base64.getEncoder().encodeToString(audio)
                                    )));
                                } else {
                                    sink.tryEmitNext(adapter.encodeOutboundAudio(ctx.getStreamSid(), audio));
                                }
                            }
                        }
                    });
        } finally {
            firstSentenceArrived.set(true);
            if (fillerTask != null) {
                fillerTask.cancel(false);
            }
        }

        if (turnGeneration.get() == myGen && isBrowser) {
            Map<String, Object> doneFrame = new LinkedHashMap<>();
            doneFrame.put("event", "ai_turn_done");
            doneFrame.put("text", outcome.replyText());
            doneFrame.put("totalChunks", chunkIdx.get());
            doneFrame.put("hasAudio", ttsReady);
            TextToSpeechStrategy activeTts = ttsProviderFactory.resolveForLanguage(lang);
            doneFrame.put("ttsProvider", (ttsReady && activeTts != null) ? activeTts.providerName() : "BROWSER_FALLBACK");
            doneFrame.put("verificationLevel", outcome.verificationLevel());
            doneFrame.put("conversationState", outcome.conversationState());
            doneFrame.put("ownershipState", ctx.getOwnershipState());
            doneFrame.put("conversationId", outcome.conversationId() != null ? outcome.conversationId() : ctx.getConversationId());
            doneFrame.put("ticketNumber", outcome.ticketNumber());
            sink.tryEmitNext(safeJson(doneFrame));
            if (outcome.shouldEndCall()) {
                sink.tryEmitNext(safeJson(Map.of(
                        "event", "auto_hangup",
                        "text", outcome.replyText() != null ? outcome.replyText() : "",
                        "hasAudio", ttsReady
                )));
            }
        }
        ctx.setState(VoiceSessionState.LISTENING);
    }

    private String safeJson(Map<String, Object> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private String[] extractProviderAndTenant(URI uri) {
        if (uri == null || uri.getPath() == null) {
            return new String[]{"BROWSER", "default"};
        }
        String[] segs = uri.getPath().split("/");
        String provider = segs.length >= 4 ? segs[3] : "BROWSER";
        String tenantKey = segs.length >= 5 ? segs[4] : "default";
        return new String[]{provider, tenantKey};
    }
}
