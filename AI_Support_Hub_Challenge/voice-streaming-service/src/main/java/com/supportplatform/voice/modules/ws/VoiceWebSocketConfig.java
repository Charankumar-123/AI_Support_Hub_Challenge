package com.supportplatform.voice.modules.ws;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.server.support.HandshakeWebSocketService;
import org.springframework.web.reactive.socket.server.support.WebSocketHandlerAdapter;
import org.springframework.web.reactive.socket.server.upgrade.ReactorNettyRequestUpgradeStrategy;
import reactor.netty.http.server.WebsocketServerSpec;

import java.util.Map;

@Configuration
@RequiredArgsConstructor
public class VoiceWebSocketConfig {

    private static final int MAX_FRAME_BYTES = 4 * 1024 * 1024;

    private final VoiceMediaStreamWebSocketHandler mediaStreamHandler;

    @Bean
    public HandlerMapping voiceWebSocketHandlerMapping() {
        SimpleUrlHandlerMapping mapping = new SimpleUrlHandlerMapping();
        mapping.setOrder(-1);
        mapping.setUrlMap(Map.<String, WebSocketHandler>of(
                "/ws/voice/**", mediaStreamHandler
        ));
        return mapping;
    }

    @Bean
    public WebSocketHandlerAdapter voiceWebSocketHandlerAdapter() {
        ReactorNettyRequestUpgradeStrategy upgradeStrategy = new ReactorNettyRequestUpgradeStrategy(() ->
                WebsocketServerSpec.builder().maxFramePayloadLength(MAX_FRAME_BYTES));
        return new WebSocketHandlerAdapter(new HandshakeWebSocketService(upgradeStrategy));
    }
}
