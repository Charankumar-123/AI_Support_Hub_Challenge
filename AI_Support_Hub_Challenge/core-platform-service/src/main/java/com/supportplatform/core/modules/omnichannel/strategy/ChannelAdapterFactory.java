package com.supportplatform.core.modules.omnichannel.strategy;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.omnichannel.ChannelType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Factory Pattern resolving the matching ChannelAdapterStrategy by ChannelType.
 */
@Component
public class ChannelAdapterFactory {

    private final Map<ChannelType, ChannelAdapterStrategy> strategies = new EnumMap<>(ChannelType.class);

    public ChannelAdapterFactory(List<ChannelAdapterStrategy> adapterStrategies) {
        for (ChannelAdapterStrategy strategy : adapterStrategies) {
            strategies.put(strategy.getChannelType(), strategy);
        }
    }

    public ChannelAdapterStrategy getAdapter(ChannelType channelType) {
        ChannelAdapterStrategy adapter = strategies.get(channelType);
        if (adapter == null) {
            throw new ApiException("Unsupported omnichannel adapter: " + channelType, HttpStatus.BAD_REQUEST);
        }
        return adapter;
    }
}
