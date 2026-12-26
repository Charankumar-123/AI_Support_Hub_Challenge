package com.supportplatform.voice.modules.speech;

import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * RMS energy-based Voice Activity Detection (VAD) PCM16-to-WAV adapter for
 * REST-based Indic STT
 * providers (AI4BHARAT_LOCAL, BHASHINI, SARVAM). Buffers speech frames until
 * ~1350ms of trailing
 * silence, wraps them in a 16kHz mono WAV header, and dispatches transcription
 * asynchronously.
 */
@Slf4j
public class VadUtteranceSttClient implements LiveSttSession {

    private static final int SAMPLE_RATE = 16000;
    private static final double SPEECH_RMS_THRESHOLD = 520.0;
    private static final int MIN_CONSECUTIVE_SPEECH_FRAMES = 3;
    private static final int PRE_ROLL_MAX_FRAMES = 4; // ~300ms circular pre-roll so opening syllables are never clipped
    private static final long DEFAULT_SILENCE_COMMIT_MS = 1350L;
    private static final int MIN_SPEECH_BYTES = 22_000; // ~0.69s at 16kHz 16-bit mono
    private static final int MAX_BUFFER_BYTES = 640_000; // ~20s safety cap

    private final SttProviderFactory sttProviderFactory;
    private final Supplier<String> languageSupplier;
    private final Consumer<String> onFinalUtterance;
    private final long silenceCommitMs;
    private final ByteArrayOutputStream speechBuffer = new ByteArrayOutputStream();
    private final Deque<byte[]> preRollRing = new ArrayDeque<>(PRE_ROLL_MAX_FRAMES);
    private final Object bufferLock = new Object();

    private volatile boolean open = true;
    private volatile boolean speaking = false;
    private volatile int consecutiveSpeechFrames = 0;
    private volatile long lastSpeechAtMs = 0L;

    public VadUtteranceSttClient(
            SttProviderFactory sttProviderFactory,
            Supplier<String> languageSupplier,
            Consumer<String> onFinalUtterance) {
        this(sttProviderFactory, languageSupplier, onFinalUtterance, DEFAULT_SILENCE_COMMIT_MS);
    }

    VadUtteranceSttClient(
            SttProviderFactory sttProviderFactory,
            Supplier<String> languageSupplier,
            Consumer<String> onFinalUtterance,
            long silenceCommitMs) {
        this.sttProviderFactory = sttProviderFactory;
        this.languageSupplier = languageSupplier;
        this.onFinalUtterance = onFinalUtterance;
        this.silenceCommitMs = Math.max(100L, silenceCommitMs);
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    @Override
    public void sendPcmAudio(byte[] pcm16Bytes) {
        if (!open || pcm16Bytes == null || pcm16Bytes.length < 2) {
            return;
        }
        double rms = computeRms(pcm16Bytes);
        long now = System.currentTimeMillis();
        byte[] readyToTranscribe = null;

        synchronized (bufferLock) {
            if (rms >= SPEECH_RMS_THRESHOLD) {
                if (!speaking && consecutiveSpeechFrames == 0) {
                    // Prepend ~300ms pre-roll audio so the very first consonant/syllable is
                    // preserved
                    for (byte[] pre : preRollRing) {
                        speechBuffer.write(pre, 0, pre.length);
                    }
                    preRollRing.clear();
                }
                consecutiveSpeechFrames++;
                lastSpeechAtMs = now;
                if (speechBuffer.size() < MAX_BUFFER_BYTES) {
                    speechBuffer.write(pcm16Bytes, 0, pcm16Bytes.length);
                }
                if (consecutiveSpeechFrames >= MIN_CONSECUTIVE_SPEECH_FRAMES) {
                    speaking = true;
                }
            } else if (speaking) {
                consecutiveSpeechFrames = 0;
                if (speechBuffer.size() < MAX_BUFFER_BYTES) {
                    speechBuffer.write(pcm16Bytes, 0, pcm16Bytes.length);
                }
                if (now - lastSpeechAtMs >= silenceCommitMs) {
                    speaking = false;
                    if (speechBuffer.size() >= MIN_SPEECH_BYTES) {
                        readyToTranscribe = speechBuffer.toByteArray();
                    }
                    speechBuffer.reset();
                    preRollRing.clear();
                }
            } else {
                consecutiveSpeechFrames = 0;
                speechBuffer.reset();
                if (preRollRing.size() >= PRE_ROLL_MAX_FRAMES) {
                    preRollRing.pollFirst();
                }
                preRollRing.addLast(pcm16Bytes.clone());
            }
        }

        if (readyToTranscribe != null) {
            final byte[] wavBytes = wrapPcm16AsWav(readyToTranscribe, SAMPLE_RATE);
            final String lang = languageSupplier.get();
            CompletableFuture.runAsync(() -> transcribeAndEmit(wavBytes, lang));
        }
    }

    private void transcribeAndEmit(byte[] wavBytes, String languageCode) {
        SpeechToTextStrategy primary = sttProviderFactory.resolveForLanguage(languageCode);
        if (primary == null || !primary.isConfigured()) {
            log.warn("No configured STT provider available for language={}", languageCode);
            return;
        }
        log.info("VAD captured {} bytes for lang={}; sending to {}", wavBytes.length, languageCode,
                primary.providerName());
        String transcript = primary.transcribeAudio(wavBytes, "audio/wav", languageCode);
        if ((transcript == null || transcript.isBlank())) {
            var failover = sttProviderFactory.resolveFailover(primary.providerName(), languageCode);
            if (failover.isPresent()) {
                log.info("Primary STT {} returned empty for lang={}; failing over to {}",
                        primary.providerName(), languageCode, failover.get().providerName());
                transcript = failover.get().transcribeAudio(wavBytes, "audio/wav", languageCode);
            }
        }
        if (transcript != null && !transcript.isBlank()) {
            onFinalUtterance.accept(transcript.trim());
        } else {
            log.info("STT returned empty transcript for lang={} ({} bytes)", languageCode, wavBytes.length);
        }
    }

    @Override
    public void resetTurnBuffer() {
        synchronized (bufferLock) {
            speaking = false;
            consecutiveSpeechFrames = 0;
            lastSpeechAtMs = 0L;
            speechBuffer.reset();
            preRollRing.clear();
        }
    }

    @Override
    public void close() {
        open = false;
        resetTurnBuffer();
    }

    private double computeRms(byte[] pcm16) {
        int samples = pcm16.length / 2;
        if (samples == 0)
            return 0.0;
        double sumSq = 0.0;
        for (int i = 0; i < samples * 2; i += 2) {
            short s = (short) ((pcm16[i] & 0xFF) | (pcm16[i + 1] << 8));
            sumSq += (double) s * s;
        }
        return Math.sqrt(sumSq / samples);
    }

    static byte[] wrapPcm16AsWav(byte[] pcmData, int sampleRate) {
        int byteRate = sampleRate * 2;
        ByteBuffer header = ByteBuffer.allocate(44 + pcmData.length).order(ByteOrder.LITTLE_ENDIAN);
        header.put(new byte[] { 'R', 'I', 'F', 'F' });
        header.putInt(36 + pcmData.length);
        header.put(new byte[] { 'W', 'A', 'V', 'E' });
        header.put(new byte[] { 'f', 'm', 't', ' ' });
        header.putInt(16);
        header.putShort((short) 1); // PCM
        header.putShort((short) 1); // Mono
        header.putInt(sampleRate);
        header.putInt(byteRate);
        header.putShort((short) 2); // BlockAlign
        header.putShort((short) 16); // BitsPerSample
        header.put(new byte[] { 'd', 'a', 't', 'a' });
        header.putInt(pcmData.length);
        header.put(pcmData);
        return header.array();
    }
}
