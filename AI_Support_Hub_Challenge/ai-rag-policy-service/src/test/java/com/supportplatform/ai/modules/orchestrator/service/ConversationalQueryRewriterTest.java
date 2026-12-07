package com.supportplatform.ai.modules.orchestrator.service;

import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmGenerationResult;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.OrchestrateTurnRequestDto;
import com.supportplatform.ai.modules.orchestrator.strategy.LlmProviderStrategy;
import com.supportplatform.ai.modules.studio.entity.AiAgentEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ConversationalQueryRewriterTest {

    private final ConversationalQueryRewriter rewriter = new ConversationalQueryRewriter(true, 400);

    @AfterEach
    void tearDown() {
        rewriter.shutdown();
    }

    @Test
    void bypassesLlmForStandaloneQuestionsWithZeroLatency() {
        LlmProviderStrategy strategy = mock(LlmProviderStrategy.class);
        when(strategy.isConfigured()).thenReturn(true);

        List<LlmChatMessage> history = List.of(
                LlmChatMessage.builder().role("user").content("What are your support hours?").build()
        );

        String result = rewriter.rewriteForRetrieval("Where can I download my invoice?", history, strategy, "test-model");

        assertThat(result).isEqualTo("Where can I download my invoice?");
        verify(strategy, never()).generate(anyString(), anyList());
    }

    @Test
    void rewritesAnaphoricFollowUpUsingConversationHistory() {
        LlmProviderStrategy strategy = mock(LlmProviderStrategy.class);
        when(strategy.isConfigured()).thenReturn(true);
        when(strategy.generate(anyString(), anyList())).thenReturn(LlmGenerationResult.builder()
                .content("What other subscription plans are available besides Starter?")
                .build());

        List<LlmChatMessage> history = List.of(
                LlmChatMessage.builder().role("user").content("Tell me about the Starter plan").build(),
                LlmChatMessage.builder().role("assistant").content("The Starter plan includes 3 seats.").build()
        );

        String result = rewriter.rewriteForRetrieval("Do you have any other thing?", history, strategy, "test-model");

        assertThat(result).isEqualTo("What other subscription plans are available besides Starter?");
    }

    @Test
    void fallsBackToDeterministicContextMergeWhenRewriteFails() {
        LlmProviderStrategy strategy = mock(LlmProviderStrategy.class);
        when(strategy.isConfigured()).thenReturn(true);
        when(strategy.generate(anyString(), anyList())).thenThrow(new RuntimeException("timeout"));

        List<LlmChatMessage> history = List.of(
                LlmChatMessage.builder().role("user").content("What are the available tiers?").build()
        );

        String result = rewriter.rewriteForRetrieval("What about the other one?", history, strategy, "test-model");

        assertThat(result).contains("What are the available tiers?").contains("What about the other one?");
    }

    @Test
    void promptAssemblyEnforcesStrictGroundingAndVoiceBrevity() {
        PromptAssemblyService assembler = new PromptAssemblyService();
        OrchestrateTurnRequestDto req = new OrchestrateTurnRequestDto();
        req.setChannel("WEB_VOICE_CHAT");
        req.setCustomerMessage("What plans do you offer?");

        List<LlmChatMessage> messages = assembler.buildPromptMessages(
                AiAgentEntity.builder().defaultLanguage("English").build(),
                null,
                List.of("[FAQ · Plans] Starter and Pro plans."),
                null,
                false,
                req);

        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).getContent())
                .contains("NEVER invent categories")
                .contains("Voice Style Rules")
                .contains("Starter and Pro plans");
    }
}
