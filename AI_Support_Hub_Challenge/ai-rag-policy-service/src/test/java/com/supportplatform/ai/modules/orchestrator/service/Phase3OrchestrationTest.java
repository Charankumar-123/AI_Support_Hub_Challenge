package com.supportplatform.ai.modules.orchestrator.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.OrchestrateTurnRequestDto;
import com.supportplatform.ai.modules.orchestrator.tools.StructuredToolPlanner;
import com.supportplatform.ai.modules.orchestrator.tools.ToolPlanOutcome;
import com.supportplatform.ai.modules.studio.entity.OrganizationToolEntity;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class Phase3OrchestrationTest {

    private final FrustrationAndEscalationGuard frustrationGuard = new FrustrationAndEscalationGuard();
    private final StructuredToolPlanner toolPlanner = new StructuredToolPlanner(new ObjectMapper());
    private final PromptAssemblyService promptAssembler = new PromptAssemblyService();

    @Test
    void detectsExplicitFrustrationAndConsecutiveLowConfidenceMisses() {
        var explicit = frustrationGuard.assess("That's not what I asked at all.", List.of(), List.of());
        assertThat(explicit.frustrated()).isTrue();
        assertThat(explicit.recommendHumanHandoff()).isTrue();
        assertThat(explicit.promptGuidance()).containsIgnoringCase("human specialist");

        List<LlmChatMessage> missHistory = List.of(
                LlmChatMessage.builder().role("user").content("Do you support custom SSO?").build(),
                LlmChatMessage.builder().role("assistant").content("I don't have that exact detail on file.").build()
        );
        var consecutive = frustrationGuard.assess("What about SAML?", missHistory, List.of());
        assertThat(consecutive.recommendHumanHandoff()).isTrue();
    }

    @Test
    void structuredToolPlannerAsksForMissingRequiredSchemaSlotBeforeExecution() {
        OrganizationToolEntity refundTool = OrganizationToolEntity.builder()
                .toolName("process_refund")
                .riskLevel("HIGH")
                .isEnabled(true)
                .inputSchemaJson("{\"required\":[\"order_id\",\"email\"],\"prompts\":{\"order_id\":\"your order reference number\",\"email\":\"your email address\"}}")
                .build();

        ToolPlanOutcome missingOrder = toolPlanner.plan("Please process a refund for me", List.of(), List.of(refundTool));
        assertThat(missingOrder.decision()).isEqualTo(ToolPlanOutcome.Decision.ASK_MISSING_SLOT);
        assertThat(missingOrder.missingSlotName()).isEqualTo("order_id");
        assertThat(missingOrder.slotFollowUpPrompt()).contains("order reference number");

        ToolPlanOutcome satisfied = toolPlanner.plan(
                "Please refund order #ORD9921 for alex@example.com", List.of(), List.of(refundTool));
        assertThat(satisfied.decision()).isEqualTo(ToolPlanOutcome.Decision.EXECUTE);
        assertThat(satisfied.tool().getToolName()).isEqualTo("process_refund");
    }

    @Test
    void promptAssemblerInjectsBargeInMemoryAndSlotFillingInstructions() {
        OrchestrateTurnRequestDto req = new OrchestrateTurnRequestDto();
        req.setChannel("WEB_VOICE_CHAT");
        req.setCustomerMessage("Actually just tell me the price.");
        req.setInterruptedAssistantPrefix("We offer three tiers including Starter with...");

        List<LlmChatMessage> messages = promptAssembler.buildPromptMessages(
                null, null, List.of(), null, false, req,
                "Be empathetic.", "Ask for their order reference.");

        assertThat(messages.get(0).getContent())
                .contains("Interruption Context")
                .contains("We offer three tiers including Starter")
                .contains("Empathy & Escalation Guidance: Be empathetic.")
                .contains("Slot-Filling Instruction: Ask for their order reference.");
    }

    @Test
    void confirmsHandoffOfferWhenCallerRepliesAffirmatively() {
        List<LlmChatMessage> offerHistory = List.of(
                LlmChatMessage.builder().role("user").content("Can I book a room?").build(),
                LlmChatMessage.builder().role("assistant")
                        .content("I would be happy to connect you with our reservations team to set that up.")
                        .build()
        );

        assertThat(frustrationGuard.isConfirmingHandoffOffer("Yeah. Sure. Proceed.", offerHistory)).isTrue();
        assertThat(frustrationGuard.isConfirmingHandoffOffer("No thanks.", offerHistory)).isFalse();
        assertThat(frustrationGuard.isConfirmingHandoffOffer("Yeah. Sure.", List.of(
                LlmChatMessage.builder().role("assistant").content("Would you like to know more about our plans?").build()
        ))).isFalse();
    }

    @Test
    void detectsRepeatedNonLatinQuestionViaUnicodeTokenization() {
        List<LlmChatMessage> tamilHistory = List.of(
                LlmChatMessage.builder().role("user").content("எத்தனை அறைகள் உள்ளன ஹோட்டலில்").build(),
                LlmChatMessage.builder().role("assistant").content("மன்னிக்கவும்.").build()
        );
        var repeated = frustrationGuard.assess("எத்தனை அறைகள் உள்ளன ஹோட்டலில்", tamilHistory, List.of());
        assertThat(repeated.frustrated()).isTrue();
        assertThat(repeated.recommendHumanHandoff()).isTrue();
    }

    @Test
    void structuredToolPlannerMatchesArbitraryNonCommerceDomainTools() {
        OrganizationToolEntity bankingTool = OrganizationToolEntity.builder()
                .toolName("freeze_card")
                .riskLevel("HIGH")
                .isEnabled(true)
                .inputSchemaJson("{\"required\":[\"card_id\"],\"prompts\":{\"card_id\":\"the last 4 digits of your card\"}}")
                .build();
        OrganizationToolEntity eduTool = OrganizationToolEntity.builder()
                .toolName("enroll_course")
                .riskLevel("MEDIUM")
                .isEnabled(true)
                .build();

        ToolPlanOutcome missingCard = toolPlanner.plan("Please freeze my card immediately", List.of(), List.of(bankingTool, eduTool));
        assertThat(missingCard.decision()).isEqualTo(ToolPlanOutcome.Decision.ASK_MISSING_SLOT);
        assertThat(missingCard.tool().getToolName()).isEqualTo("freeze_card");

        ToolPlanOutcome satisfiedCard = toolPlanner.plan("Please freeze my card #4421", List.of(), List.of(bankingTool, eduTool));
        assertThat(satisfiedCard.decision()).isEqualTo(ToolPlanOutcome.Decision.EXECUTE);
        assertThat(satisfiedCard.tool().getToolName()).isEqualTo("freeze_card");

        ToolPlanOutcome enrolled = toolPlanner.plan("Enroll me in course #CS101", List.of(), List.of(bankingTool, eduTool));
        assertThat(enrolled.decision()).isEqualTo(ToolPlanOutcome.Decision.EXECUTE);
        assertThat(enrolled.tool().getToolName()).isEqualTo("enroll_course");
    }
}
