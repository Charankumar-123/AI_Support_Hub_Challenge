package com.supportplatform.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.reactive.socket.server.upgrade.ReactorNettyRequestUpgradeStrategy;
import reactor.netty.http.server.WebsocketServerSpec;

/**
 * Raises inbound WebSocket max frame payload length to 4 MB so browser audio chunks
 * and Deepgram Aura-2 MP3 audio frames never exceed Netty's default 64 KB limit.
 */
@Configuration
public class GatewayWebSocketConfig {

    private static final int MAX_FRAME_BYTES = 4 * 1024 * 1024;

    @Bean
    @Primary
    public ReactorNettyRequestUpgradeStrategy gatewayReactorNettyRequestUpgradeStrategy() {
        return new ReactorNettyRequestUpgradeStrategy(() ->
                WebsocketServerSpec.builder().maxFramePayloadLength(MAX_FRAME_BYTES));
    }
}
