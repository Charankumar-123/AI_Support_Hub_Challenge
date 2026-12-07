package com.supportplatform.voice.modules.transport;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VoiceTransportAdapterFactoryTest {

    @Test
    void shouldResolveAndParseTwilioExotelAndBrowserFrames() {
        ObjectMapper mapper = new ObjectMapper();
        var twilio = new TwilioMediaStreamAdapter(mapper);
        var exotel = new ExotelMediaStreamAdapter(mapper);
        var browser = new BrowserVoiceWebSocketAdapter(mapper);
        var factory = new VoiceTransportAdapterFactory(List.of(twilio, exotel, browser));

        assertThat(factory.resolve("twilio").providerKey()).isEqualTo("TWILIO");
        assertThat(factory.resolve("exotel").providerKey()).isEqualTo("EXOTEL");
        assertThat(factory.resolve("browser").providerKey()).isEqualTo("BROWSER");
        assertThat(factory.resolve("unknown").providerKey()).isEqualTo("BROWSER");

        String payloadB64 = Base64.getEncoder().encodeToString(new byte[]{1, 2, 3, 4});
        VoiceTransportEvent mediaEvent = twilio.parseInboundFrame(
                "{\"event\":\"media\",\"streamSid\":\"MZ123\",\"media\":{\"payload\":\"" + payloadB64 + "\"}}");
        assertThat(mediaEvent.getType()).isEqualTo(VoiceTransportEvent.Type.AUDIO_CHUNK);
        assertThat(mediaEvent.getStreamSid()).isEqualTo("MZ123");
        assertThat(mediaEvent.getAudioPayload()).containsExactly(1, 2, 3, 4);

        VoiceTransportEvent dtmfEvent = twilio.parseInboundFrame(
                "{\"event\":\"dtmf\",\"streamSid\":\"MZ123\",\"dtmf\":{\"digit\":\"7\"}}");
        assertThat(dtmfEvent.getType()).isEqualTo(VoiceTransportEvent.Type.DTMF_DIGIT);
        assertThat(dtmfEvent.getDtmfDigit()).isEqualTo("7");
    }
}
