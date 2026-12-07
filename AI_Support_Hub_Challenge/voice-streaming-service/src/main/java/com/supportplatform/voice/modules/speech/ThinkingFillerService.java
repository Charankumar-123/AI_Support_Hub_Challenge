package com.supportplatform.voice.modules.speech;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Latency-masking multilingual "thinking filler" service for natural voice conversations.
 * Pre-caches short, domain-agnostic TTS audio cues per language and plays one only if the primary
 * LLM has not emitted its first spoken sentence within the configured threshold (default 750ms).
 */
@Slf4j
@Component
public class ThinkingFillerService {

    private static final int MAX_CACHE_ENTRIES = 64;
    private static final Map<String, List<String>> LOCALIZED_FILLERS = Map.of(
            "en", List.of("One sec...", "Sure, let me check.", "Just a moment."),
            "hi", List.of("एक सेकंड...", "जी, अभी देखती हूँ।"),
            "ta", List.of("ஒரு செகண்ட்...", "சரிங்க, பாக்குறேன்."),
            "te", List.of("ఒక్క సెకండ్...", "సరే, చూస్తున్నాను."),
            "kn", List.of("ಒಂದು ಸೆಕೆಂಡ್...", "ಸರಿ, ನೋಡ್ತೀನಿ."),
            "ml", List.of("ഒരു സെക്കൻഡ്...", "ശരി, നോക്കാം."),
            "mr", List.of("एक सेकंद...", "थांबा, बघते."),
            "bn", List.of("এক সেকেন্ড...", "দেখছি।"),
            "gu", List.of("એક સેકન્ડ...", "જોઉં છું.")
    );

    private final TtsProviderFactory ttsProviderFactory;
    private final boolean enabled;
    private final long delayMs;
    private final AtomicInteger rotationCounter = new AtomicInteger(0);
    private final Map<String, byte[]> audioCache = new ConcurrentHashMap<>();

    @Autowired
    public ThinkingFillerService(
            TtsProviderFactory ttsProviderFactory,
            @Value("${platform.voice.filler.enabled:true}") boolean enabled,
            @Value("${platform.voice.filler.delay-ms:1800}") long delayMs) {
        this.ttsProviderFactory = ttsProviderFactory;
        this.enabled = enabled;
        this.delayMs = Math.max(250L, delayMs);
    }

    public ThinkingFillerService(TextToSpeechStrategy singleStrategy, boolean enabled, long delayMs) {
        this(new TtsProviderFactory(List.of(singleStrategy), "AUTO", "AI4BHARAT_LOCAL"), enabled, delayMs);
    }

    public ScheduledFuture<?> scheduleFillerIfSlow(
            ScheduledExecutorService scheduler,
            BooleanSupplier isTurnStillActive,
            AtomicBoolean firstSentenceArrived,
            String encoding,
            int sampleRate,
            Consumer<byte[]> onFillerAudio) {
        return scheduleFillerIfSlow(scheduler, isTurnStillActive, firstSentenceArrived, encoding, sampleRate, "en", onFillerAudio);
    }

    public ScheduledFuture<?> scheduleFillerIfSlow(
            ScheduledExecutorService scheduler,
            BooleanSupplier isTurnStillActive,
            AtomicBoolean firstSentenceArrived,
            String encoding,
            int sampleRate,
            String languageCode,
            Consumer<byte[]> onFillerAudio) {
        if (!enabled || !ttsProviderFactory.hasAnyConfiguredProvider() || scheduler == null) {
            return null;
        }
        return scheduler.schedule(() -> {
            if (firstSentenceArrived.get() || !isTurnStillActive.getAsBoolean()) {
                return;
            }
            byte[] audio = getOrSynthesizeNextFiller(encoding, sampleRate, languageCode);
            if (audio.length == 0) {
                return;
            }
            if (!firstSentenceArrived.get() && isTurnStillActive.getAsBoolean()) {
                onFillerAudio.accept(audio);
            }
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    protected byte[] getOrSynthesizeNextFiller(String encoding, int sampleRate, String languageCode) {
        String baseLang = BhashiniSttStrategy.toIso2(languageCode != null ? languageCode : "en");
        List<String> phrases = LOCALIZED_FILLERS.getOrDefault(baseLang, LOCALIZED_FILLERS.get("en"));
        int idx = Math.floorMod(rotationCounter.getAndIncrement(), phrases.size());
        String phrase = phrases.get(idx);
        String key = baseLang + "|" + phrase + "|" + encoding + "|" + sampleRate;
        byte[] cached = audioCache.get(key);
        if (cached != null) {
            return cached;
        }
        try {
            byte[] synthesized = ttsProviderFactory.synthesizeWithFailover(phrase, encoding, sampleRate, languageCode);
            if (synthesized != null && synthesized.length > 0) {
                if (audioCache.size() >= MAX_CACHE_ENTRIES) {
                    audioCache.clear();
                }
                audioCache.put(key, synthesized);
                return synthesized;
            }
        } catch (Exception ex) {
            log.debug("Thinking filler TTS synthesis skipped: {}", ex.getMessage());
        }
        return new byte[0];
    }
}
