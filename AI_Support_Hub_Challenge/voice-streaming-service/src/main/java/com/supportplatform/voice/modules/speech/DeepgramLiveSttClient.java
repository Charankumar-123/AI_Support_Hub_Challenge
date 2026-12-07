package com.supportplatform.voice.modules.speech;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Live Streaming Deepgram Nova-2 WebSocket STT Client (wss://api.deepgram.com/v1/listen).
 * Includes:
 *   - Natural 750ms endpointing + trailing-word incomplete-sentence guard so callers aren't cut off mid-thought.
 *   - Official Deepgram {"type":"KeepAlive"} heartbeat every 5s so the stream NEVER times out
 *     while the LLM is thinking or the AI is speaking.
 *   - Automatic transparent reconnect if Deepgram ever closes the socket between turns.
 */
@Slf4j
public class DeepgramLiveSttClient implements LiveSttSession {

    private final ObjectMapper objectMapper;
    private final HttpClient sharedHttpClient;
    private final ScheduledExecutorService sharedScheduler;
    private final TurnEndpointingPolicy endpointingPolicy;
    private final String apiKey;
    private final String model;
    private final String url;
    private final Consumer<String> onInterimTranscript;
    private final Consumer<String> onFinalUtterance;
    private final StringBuilder utteranceAccumulator = new StringBuilder();
    private final Object reconnectLock = new Object();
    private final ScheduledFuture<?> keepAliveFuture;

    private volatile WebSocket webSocket;
    private volatile ScheduledFuture<?> deferredFlushFuture;
    private volatile boolean open;
    private volatile boolean closedByCaller;

    public DeepgramLiveSttClient(
            ObjectMapper objectMapper,
            HttpClient sharedHttpClient,
            ScheduledExecutorService sharedScheduler,
            String apiKey,
            String model,
            Consumer<String> onInterimTranscript,
            Consumer<String> onFinalUtterance) {
        this(objectMapper, sharedHttpClient, sharedScheduler, new AdaptiveTurnEndpointingPolicy(),
                apiKey, model, onInterimTranscript, onFinalUtterance);
    }

    public DeepgramLiveSttClient(
            ObjectMapper objectMapper,
            HttpClient sharedHttpClient,
            ScheduledExecutorService sharedScheduler,
            TurnEndpointingPolicy endpointingPolicy,
            String apiKey,
            String model,
            Consumer<String> onInterimTranscript,
            Consumer<String> onFinalUtterance) {
        this.objectMapper = objectMapper;
        this.sharedHttpClient = sharedHttpClient;
        this.sharedScheduler = sharedScheduler;
        this.endpointingPolicy = endpointingPolicy != null ? endpointingPolicy : new AdaptiveTurnEndpointingPolicy();
        this.apiKey = apiKey;
        this.model = model;
        this.onInterimTranscript = onInterimTranscript;
        this.onFinalUtterance = onFinalUtterance;
        this.url = "wss://api.deepgram.com/v1/listen?model=" + model
                + "&encoding=linear16&sample_rate=16000&channels=1"
                + "&interim_results=true&endpointing=600&utterance_end_ms=1400&smart_format=true";

        connectInternal();

        // Deepgram closes idle sockets after 10s without audio; KeepAlive every 5s keeps it alive across turns
        this.keepAliveFuture = sharedScheduler.scheduleAtFixedRate(() -> {
            if (!closedByCaller && isOpen()) {
                try {
                    webSocket.sendText("{\"type\":\"KeepAlive\"}", true);
                } catch (Exception ex) {
                    open = false;
                }
            }
        }, 5, 5, TimeUnit.SECONDS);
    }

    private void connectInternal() {
        synchronized (reconnectLock) {
            if (closedByCaller || isOpen()) {
                return;
            }
            try {
                this.webSocket = sharedHttpClient.newWebSocketBuilder()
                        .header("Authorization", "Token " + apiKey)
                        .buildAsync(URI.create(url), new Listener())
                        .join();
                this.open = true;
                log.info("Opened Deepgram Live STT WebSocket (model={})", model);
            } catch (Exception ex) {
                log.warn("Failed to open Deepgram Live STT WebSocket: {}", ex.getMessage());
                this.open = false;
            }
        }
    }

    public boolean isOpen() {
        return open && webSocket != null;
    }

    public void sendPcmAudio(byte[] pcm16Bytes) {
        if (closedByCaller || pcm16Bytes == null || pcm16Bytes.length == 0) {
            return;
        }
        if (!isOpen()) {
            connectInternal();
        }
        if (!isOpen()) {
            return;
        }
        try {
            webSocket.sendBinary(ByteBuffer.wrap(pcm16Bytes), true);
        } catch (Exception ex) {
            open = false;
            log.debug("Deepgram Live STT sendBinary failed, will reconnect on next frame: {}", ex.getMessage());
        }
    }

    public void close() {
        closedByCaller = true;
        open = false;
        if (keepAliveFuture != null) {
            keepAliveFuture.cancel(false);
        }
        cancelDeferredFlush();
        WebSocket ws = this.webSocket;
        this.webSocket = null;
        if (ws != null) {
            try {
                ws.sendText("{\"type\":\"CloseStream\"}", true);
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
            } catch (Exception ignored) {
            }
        }
    }

    private class Listener implements WebSocket.Listener {
        private final StringBuilder textBuffer = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket ws, CharSequence data, boolean last) {
            textBuffer.append(data);
            if (last) {
                String json = textBuffer.toString();
                textBuffer.setLength(0);
                handleDeepgramMessage(json);
            }
            ws.request(1);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket ws, int statusCode, String reason) {
            open = false;
            log.info("Deepgram Live STT WebSocket closed (code={}, reason={})", statusCode, reason);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void onError(WebSocket ws, Throwable error) {
            open = false;
            log.warn("Deepgram Live STT WebSocket error: {}", error.getMessage());
        }
    }

    private void handleDeepgramMessage(String json) {
        try {
            JsonNode root = objectMapper.readTree(json);
            String type = root.path("type").asText("");
            if ("UtteranceEnd".equals(type)) {
                flushFinalUtterance();
                return;
            }
            if (!"Results".equals(type)) {
                return;
            }
            String transcript = root.path("channel").path("alternatives").path(0).path("transcript").asText("").trim();
            boolean isFinal = root.path("is_final").asBoolean(false);
            boolean speechFinal = root.path("speech_final").asBoolean(false);

            if (!transcript.isEmpty()) {
                cancelDeferredFlush();
                if (isFinal) {
                    synchronized (utteranceAccumulator) {
                        if (!utteranceAccumulator.isEmpty()) utteranceAccumulator.append(' ');
                        utteranceAccumulator.append(transcript);
                    }
                    onInterimTranscript.accept(utteranceAccumulator.toString());
                } else {
                    String preview = utteranceAccumulator.isEmpty()
                            ? transcript
                            : utteranceAccumulator + " " + transcript;
                    onInterimTranscript.accept(preview);
                }
            }

            if (speechFinal) {
                String current;
                synchronized (utteranceAccumulator) {
                    current = utteranceAccumulator.toString().trim();
                }
                long holdMs = endpointingPolicy.computeDeferredFlushDelayMs(current);
                if (holdMs > 0) {
                    scheduleDeferredFlush(holdMs);
                } else {
                    flushFinalUtterance();
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void scheduleDeferredFlush(long delayMs) {
        cancelDeferredFlush();
        if (!closedByCaller) {
            deferredFlushFuture = sharedScheduler.schedule(this::flushFinalUtterance, delayMs, TimeUnit.MILLISECONDS);
        }
    }

    private void cancelDeferredFlush() {
        ScheduledFuture<?> existing = deferredFlushFuture;
        if (existing != null && !existing.isDone()) {
            existing.cancel(false);
        }
    }

    private void flushFinalUtterance() {
        cancelDeferredFlush();
        String complete;
        synchronized (utteranceAccumulator) {
            complete = utteranceAccumulator.toString().trim();
            utteranceAccumulator.setLength(0);
        }
        if (!complete.isEmpty()) {
            onFinalUtterance.accept(complete);
        }
    }
}
