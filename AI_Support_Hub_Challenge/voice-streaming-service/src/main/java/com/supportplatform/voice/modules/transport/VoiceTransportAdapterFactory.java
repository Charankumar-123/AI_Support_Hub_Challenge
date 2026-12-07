package com.supportplatform.voice.modules.transport;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class VoiceTransportAdapterFactory {

    private final Map<String, VoiceTransportAdapter> adapters;

    public VoiceTransportAdapterFactory(List<VoiceTransportAdapter> adapterList) {
        this.adapters = adapterList.stream()
                .collect(Collectors.toMap(a -> a.providerKey().toUpperCase(), Function.identity()));
    }

    public VoiceTransportAdapter resolve(String provider) {
        if (provider == null || provider.isBlank()) {
            return adapters.get("BROWSER");
        }
        String normalized = provider.trim().toUpperCase();
        return adapters.getOrDefault(normalized, adapters.get("BROWSER"));
    }
}
