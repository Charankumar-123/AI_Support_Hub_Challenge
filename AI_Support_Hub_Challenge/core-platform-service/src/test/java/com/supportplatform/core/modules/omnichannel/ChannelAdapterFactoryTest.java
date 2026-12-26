package com.supportplatform.core.modules.omnichannel;

import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterFactory;
import com.supportplatform.core.modules.omnichannel.strategy.impl.EmailAdapterStrategy;
import com.supportplatform.core.modules.omnichannel.strategy.impl.MobileSdkAdapterStrategy;
import com.supportplatform.core.modules.omnichannel.strategy.impl.TelephoneCallAdapterStrategy;
import com.supportplatform.core.modules.omnichannel.strategy.impl.WebTextChatAdapterStrategy;
import com.supportplatform.core.modules.omnichannel.strategy.impl.WebVoiceChatAdapterStrategy;
import com.supportplatform.core.modules.omnichannel.strategy.impl.WhatsAppAdapterStrategy;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChannelAdapterFactoryTest {

    @Test
    void shouldResolveAndNormalizeAllOmnichannelAdapters() {
        ChannelAdapterFactory factory = new ChannelAdapterFactory(List.of(
                new WebTextChatAdapterStrategy(),
                new WebVoiceChatAdapterStrategy(),
                new TelephoneCallAdapterStrategy(),
                new WhatsAppAdapterStrategy(),
                new EmailAdapterStrategy(),
                new MobileSdkAdapterStrategy()
        ));

        for (ChannelType type : ChannelType.values()) {
            var adapter = factory.getAdapter(type);
            assertThat(adapter.getChannelType()).isEqualTo(type);

            var normalized = adapter.normalizeInbound("acme_corp", InboundChannelRequestDto.builder()
                    .senderHandle(type == ChannelType.EMAIL ? "customer@example.com" : "+919876543210")
                    .senderName("Asha")
                    .message("Check my order status")
                    .dtmfDigits("1234")
                    .build());

            assertThat(normalized.getChannelType()).isEqualTo(type);
            assertThat(normalized.getTenantKey()).isEqualTo("acme_corp");

            var outbound = adapter.formatOutboundPayload(OmnichannelReplyResponseDto.builder()
                    .replyText("Your order is out for delivery.")
                    .conversationState("AI_ACTIVE")
                    .build());
            assertThat(outbound).isNotEmpty();
        }
    }
}
