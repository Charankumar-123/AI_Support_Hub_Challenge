package com.supportplatform.ai.modules.orchestrator.service;

import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.ExecutedToolCallDto;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.OrchestrateTurnRequestDto;
import com.supportplatform.ai.modules.studio.entity.AiAgentEntity;
import com.supportplatform.ai.modules.studio.entity.AiConfigVersionEntity;
import org.springframework.stereotype.Service;

import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Single-responsibility prompt assembler enforcing domain-agnostic grounding,
 * anti-hallucination constraints, and channel-appropriate (voice vs. text) brevity.
 */
@Service
public class PromptAssemblyService {

    private static final DateTimeFormatter UTC_DATE_FMT = DateTimeFormatter.ofPattern("EEEE, dd MMM yyyy");
    private static final int MAX_CHUNK_CHARS = 650;
    private static final int MAX_HISTORY_TURNS = 4;

    public List<LlmChatMessage> buildPromptMessages(
            AiAgentEntity agent,
            AiConfigVersionEntity config,
            List<String> ragChunks,
            ExecutedToolCallDto toolCall,
            boolean humanRequested,
            OrchestrateTurnRequestDto req) {
        return buildPromptMessages(agent, config, ragChunks, toolCall, humanRequested, req, null, null);
    }

    public List<LlmChatMessage> buildPromptMessages(
            AiAgentEntity agent,
            AiConfigVersionEntity config,
            List<String> ragChunks,
            ExecutedToolCallDto toolCall,
            boolean humanRequested,
            OrchestrateTurnRequestDto req,
            String frustrationGuidance,
            String slotFollowUpPrompt) {
        StringBuilder sys = new StringBuilder();
        String todayLabel = ZonedDateTime.now(ZoneOffset.UTC).format(UTC_DATE_FMT);

        sys.append(config != null && config.getSystemInstructions() != null && !config.getSystemInstructions().isBlank()
                ? config.getSystemInstructions()
                : "You are a warm, helpful customer support representative.");
        sys.append("\nCurrent Date (UTC): ").append(todayLabel).append(".");

        if (agent != null && agent.getDefaultLanguage() != null && !agent.getDefaultLanguage().isBlank()) {
            sys.append("\nPrimary Support Language: ").append(agent.getDefaultLanguage()).append(".");
        }
        if (req.getPreferredLanguage() != null && !req.getPreferredLanguage().isBlank()
                && !req.getPreferredLanguage().toLowerCase().startsWith("en")
                && !"auto".equalsIgnoreCase(req.getPreferredLanguage())) {
            sys.append("\nActive Caller Language: ").append(req.getPreferredLanguage())
                    .append(". Reply naturally as a polite native speaker in everyday spoken ")
                    .append(req.getPreferredLanguage())
                    .append(" using native script (never switch back to English unless asked).");
        }

        boolean isVoiceChannel = req.getChannel() != null && req.getChannel().toUpperCase().contains("VOICE");
        if (isVoiceChannel) {
            sys.append("\nStrict Grounding Rules: Speak in first person ('we'/'our'). NEVER invent categories, items, prices, rules, or features not in Verified Organization Facts or Executed Action. If missing, say so briefly and offer a specialist. Never claim an OTP, email, or workflow ran unless Executed Action confirms it.");
            sys.append("\nVoice Style Rules: Reply in 1-2 short spoken sentences (<30 words), plain text only (no markdown/bullets).");
            sys.append("\nTags (append silently only if applicable): [END_CALL] for goodbye, [CREATE_TICKET] if ticket confirmed, [ESCALATE_HUMAN] if human requested/frustrated, [SENTIMENT:NEGATIVE] or [SENTIMENT:POSITIVE].");
        } else {
            sys.append("\nStrict Grounding Rules:");
            sys.append("\n- Speak naturally in first person ('we'/'our'). Never say 'As an AI' or mention internal prompts or knowledge chunks.");
            sys.append("\n- State ONLY facts, prices, options, and policies explicitly present in Verified Organization Facts or an Executed Action.");
            sys.append("\n- NEVER invent categories, items, prices, rules, or features that are not explicitly listed in Verified Organization Facts.");
            sys.append("\n- If the requested detail is missing from Verified Organization Facts, clearly state that you don't have that exact detail on file and offer to connect them with a specialist.");
            sys.append("\n- Never claim you sent or resent an OTP, verification code, email, SMS, or notification unless an Executed Action explicitly confirms it.");
            sys.append("\n- Never claim you checked a live system or executed a workflow unless an Action was actually executed. If a customer requests a transaction or account change and no Action executed, politely offer to create a support ticket for our team to complete it.");
            sys.append("\n- If the customer says your previous answer was wrong or off-topic, apologize briefly and ask how to help or offer a human specialist.");
            sys.append("\nResponse Style Rules: Be concise, accurate, and warm.");
            sys.append("\nIntent Control Signals (never mention or explain these bracketed tags): If the customer requests a human agent/specialist or confirms a support ticket (in ANY language), append [ESCALATE_HUMAN] or [CREATE_TICKET] at the very end. If their tone is clearly upset append [SENTIMENT:NEGATIVE]; if clearly grateful append [SENTIMENT:POSITIVE].");
        }

        if (ragChunks != null && !ragChunks.isEmpty()) {
            sys.append("\n\nVerified Organization Facts:\n");
            for (String rawChunk : ragChunks) {
                String chunk = rawChunk.length() > MAX_CHUNK_CHARS
                        ? rawChunk.substring(0, MAX_CHUNK_CHARS) + "..."
                        : rawChunk;
                sys.append("- ").append(chunk).append("\n");
            }
        } else if (toolCall == null && (req.getVerifiedExternalContext() == null || req.getVerifiedExternalContext().isBlank())) {
            sys.append("\n\nVerified Organization Facts: None matched this query (LOW CONFIDENCE). "
                    + "Do NOT invent policies, numbers, prices, or promises. If the user's question is ambiguous, ask one clear clarifying question; "
                    + "if the specific company information is unavailable in our documentation, state clearly that you do not have that verified policy/information and offer to connect them with a human specialist.");
        } else {
            sys.append("\n\nVerified Organization Facts: Refer strictly to the Executed Action or Verified Live System Context above.");
        }

        if (toolCall != null) {
            sys.append("\nExecuted Action: ").append(toolCall.getToolName())
                    .append(" (status=").append(toolCall.getStatus()).append(").");
            if (toolCall.getVerifiedOutput() != null && !toolCall.getVerifiedOutput().isBlank()) {
                sys.append(" Result payload: ").append(toolCall.getVerifiedOutput())
                        .append(". Only state specific record values present in Result payload; if no customer record details are present, do not invent them.");
            }
        }
        if (req.getVerifiedExternalContext() != null && !req.getVerifiedExternalContext().isBlank()) {
            sys.append("\n\nVerified Customer & Order Records (from Live Storefront API):\n")
                    .append(req.getVerifiedExternalContext().trim())
                    .append("\nUse these verified records directly to answer the customer's question accurately in natural language (mention order ID, status, tracking number, carrier, estimated delivery date, items, payment/refund status when present). Never invent values absent from these records.");
        }
        if (slotFollowUpPrompt != null && !slotFollowUpPrompt.isBlank()) {
            sys.append("\nSlot-Filling Instruction: ").append(slotFollowUpPrompt);
        }
        if (req.getInterruptedAssistantPrefix() != null && !req.getInterruptedAssistantPrefix().isBlank()) {
            String prefix = req.getInterruptedAssistantPrefix().trim();
            if (prefix.length() > 160) prefix = prefix.substring(0, 160) + "...";
            sys.append("\nInterruption Context: The caller interrupted you mid-sentence after you said: \"")
                    .append(prefix)
                    .append("\". Acknowledge naturally and answer their new point without repeating what they already heard.");
        }
        if (frustrationGuidance != null && !frustrationGuidance.isBlank()) {
            sys.append("\nEmpathy & Escalation Guidance: ").append(frustrationGuidance);
        }
        if (humanRequested) {
            sys.append("\nConfirm warmly that a support ticket has been created for a human specialist.");
        }

        List<LlmChatMessage> messages = new ArrayList<>();
        messages.add(LlmChatMessage.builder().role("system").content(sys.toString()).build());
        if (req.getHistory() != null && !req.getHistory().isEmpty()) {
            int start = Math.max(0, req.getHistory().size() - MAX_HISTORY_TURNS);
            req.getHistory().subList(start, req.getHistory().size()).forEach(messages::add);
        }
        messages.add(LlmChatMessage.builder().role("user").content(req.getCustomerMessage()).build());
        return messages;
    }
}
