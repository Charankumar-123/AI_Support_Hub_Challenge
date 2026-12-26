package com.supportplatform.voice.modules.speech;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class VadUtteranceSttClientTest {

    @Test
    void holdsUtteranceAcrossBriefPauseAndResetsTurnBufferCleanly() throws Exception {
        SpeechToTextStrategy mockStt = mock(SpeechToTextStrategy.class);
        when(mockStt.providerName()).thenReturn("AI4BHARAT_LOCAL");
        when(mockStt.isConfigured()).thenReturn(true);
        when(mockStt.transcribeAudio(any(byte[].class), eq("audio/wav"), eq("te-IN")))
                .thenReturn("మా సర్వీసులు చెప్పండి");

        SttProviderFactory factory = new SttProviderFactory(List.of(mockStt), "AUTO", "AI4BHARAT_LOCAL");
        List<String> transcripts = new CopyOnWriteArrayList<>();
        CountDownLatch latch = new CountDownLatch(1);

        // Use default 1350ms pause first to verify a 200ms silence does not cut off mid-sentence
        VadUtteranceSttClient defaultClient = new VadUtteranceSttClient(
                factory, () -> "te-IN", text -> {
                    transcripts.add(text);
                    latch.countDown();
                });

        byte[] voiced = pcmFrame((short) 2400, 4000); // 8000 bytes
        byte[] silence = pcmFrame((short) 0, 1600);    // 3200 bytes
        for (int i = 0; i < 4; i++) {
            defaultClient.sendPcmAudio(voiced);
        }
        Thread.sleep(200);
        defaultClient.sendPcmAudio(silence);
        assertThat(transcripts).isEmpty();
        defaultClient.resetTurnBuffer();
        defaultClient.sendPcmAudio(silence);
        assertThat(transcripts).isEmpty();

        // Now verify commit after silence threshold when enough speech bytes are buffered
        VadUtteranceSttClient fastClient = new VadUtteranceSttClient(
                factory, () -> "te-IN", text -> {
                    transcripts.add(text);
                    latch.countDown();
                }, 120L);
        for (int i = 0; i < 4; i++) {
            fastClient.sendPcmAudio(voiced);
        }
        Thread.sleep(160);
        fastClient.sendPcmAudio(silence);

        assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(transcripts).containsExactly("మా సర్వీసులు చెప్పండి");
    }

    private static byte[] pcmFrame(short amplitude, int sampleCount) {
        ByteBuffer buf = ByteBuffer.allocate(sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < sampleCount; i++) {
            buf.putShort(amplitude);
        }
        return buf.array();
    }
}
