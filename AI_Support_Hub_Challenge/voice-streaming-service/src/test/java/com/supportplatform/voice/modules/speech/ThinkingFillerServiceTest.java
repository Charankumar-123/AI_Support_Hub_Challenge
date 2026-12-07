package com.supportplatform.voice.modules.speech;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ThinkingFillerServiceTest {

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    @AfterEach
    void tearDown() {
        scheduler.shutdownNow();
    }

    @Test
    void emitsCachedFillerWhenLlmTakesLongerThanThreshold() throws Exception {
        TextToSpeechStrategy tts = mock(TextToSpeechStrategy.class);
        when(tts.isConfigured()).thenReturn(true);
        when(tts.synthesizeSpeech(anyString(), anyString(), anyInt())).thenReturn(new byte[]{1, 2, 3, 4});

        ThinkingFillerService service = new ThinkingFillerService(tts, true, 250);
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<byte[]> emitted = new AtomicReference<>();

        service.scheduleFillerIfSlow(
                scheduler,
                () -> true,
                new AtomicBoolean(false),
                "linear16",
                16000,
                audio -> {
                    emitted.set(audio);
                    latch.countDown();
                });

        assertThat(latch.await(1500, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(emitted.get()).containsExactly(1, 2, 3, 4);
    }

    @Test
    void doesNotEmitFillerWhenFirstSentenceArrivesEarlyOrTurnBargedIn() throws Exception {
        TextToSpeechStrategy tts = mock(TextToSpeechStrategy.class);
        when(tts.isConfigured()).thenReturn(true);

        ThinkingFillerService service = new ThinkingFillerService(tts, true, 250);
        AtomicBoolean fillerPlayed = new AtomicBoolean(false);
        AtomicBoolean firstSentenceArrived = new AtomicBoolean(true);

        service.scheduleFillerIfSlow(
                scheduler,
                () -> true,
                firstSentenceArrived,
                "linear16",
                16000,
                audio -> fillerPlayed.set(true));

        Thread.sleep(350);
        assertThat(fillerPlayed.get()).isFalse();
        verify(tts, never()).synthesizeSpeech(anyString(), anyString(), anyInt());
    }
}
