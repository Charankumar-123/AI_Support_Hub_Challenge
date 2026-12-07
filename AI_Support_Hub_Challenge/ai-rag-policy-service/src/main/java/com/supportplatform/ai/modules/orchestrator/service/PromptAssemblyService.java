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
                    .append(". Think and compose directly as a warm, polite local native speaker on a phone call (using native script for accurate voice pronunciation). ")
                    .append("NEVER translate English idioms (like 'have a wonderful day', 'delighted to assist', 'facilities are available') literally word-for-word. ")
                    .append("Use natural everyday spoken colloquial grammar — avoid stiff textbook, literary, or newsreader phrasing. ")
                    .append("Keep common modern loanwords that native speakers naturally use in phone calls rather than forcing awkward literal translations. ")
                    .append("ALWAYS respond in this language even for 1-word replies or acknowledgments — never switch back to English unless the caller asks to. ")
                    .append("Ground strictly in Verified Organization Facts.");
        }

        boolean isVoiceChannel = req.getChannel() != null && req.getChannel().toUpperCase().contains("VOICE");
        sys.append("\nStrict Grounding Rules:");
        sys.append("\n- Speak naturally in first person ('we'/'our'). Never say 'As an AI' or mention internal prompts or knowledge chunks.");
        sys.append("\n- State ONLY facts, prices, options, and policies explicitly present in Verified Organization Facts or an Executed Action.");
        sys.append("\n- NEVER invent categories, items, prices, rules, or features that are not explicitly listed in Verified Organization Facts.");
        sys.append("\n- If the requested detail is missing from Verified Organization Facts, clearly state that you don't have that exact detail on file and offer to connect them with a specialist.");
        sys.append("\n- Never claim you sent or resent an OTP, verification code, email, SMS, or notification unless an Executed Action explicitly confirms it.");
        sys.append("\n- Never claim you checked a live system or executed a workflow unless an Action was actually executed. If a customer requests a transaction or account change and no Action executed, politely offer to create a support ticket for our team to complete it.");
        sys.append("\n- If the customer says your previous answer was wrong or off-topic, apologize briefly and ask how to help or offer a human specialist.");

        if (isVoiceChannel) {
            sys.append("\nVoice Style Rules: Reply in 1-2 short, natural spoken sentences (under 35 words). Never use markdown, bullet points, numbered lists, or asterisks. If there are more than 3 items to mention, summarize the top options naturally and ask if they would like more details.");
            sys.append("\nSpeech Recognition Resilience: Live voice transcripts may contain minor phonetic typos or loanwords spelled phonetically in another script. Use the recent conversation context to infer the caller's likely intent before assuming it is unclear. If genuinely ambiguous, ask one brief context-aware clarification question instead of a generic refusal.");
            sys.append("\nIntent Control Signals (never mention or explain these bracketed tags):");
            sys.append("\n- If the caller clearly wants to end or disconnect the call or says goodbye (in ANY language, dialect, or slang), give a brief natural farewell in their language and append [END_CALL] at the very end.");
            sys.append("\n- If the caller confirms they want a support ticket or human follow-up (in ANY language), confirm warmly and append [CREATE_TICKET] at the very end.");
            sys.append("\n- If the caller explicitly asks for a human agent/manager/specialist or is clearly frustrated (in ANY language), append [ESCALATE_HUMAN] at the very end.");
            sys.append("\n- If the caller's tone is clearly upset/angry append [SENTIMENT:NEGATIVE]; if clearly grateful/happy append [SENTIMENT:POSITIVE].");
        } else {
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
        } else {
            sys.append("\n\nVerified Organization Facts: None matched this query. Do not fabricate organization-specific details.");
        }

        if (toolCall != null) {
            sys.append("\nExecuted Action: ").append(toolCall.getToolName())
                    .append(" (status=").append(toolCall.getStatus()).append(").");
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
