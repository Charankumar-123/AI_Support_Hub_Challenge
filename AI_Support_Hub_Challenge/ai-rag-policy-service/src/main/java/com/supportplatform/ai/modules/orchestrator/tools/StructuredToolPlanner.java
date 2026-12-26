package com.supportplatform.ai.modules.orchestrator.tools;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supportplatform.ai.modules.orchestrator.dto.OrchestratorDtos.LlmChatMessage;
import com.supportplatform.ai.modules.studio.entity.OrganizationToolEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Domain-agnostic, schema-driven tool planner & slot validator.
 * Separates general capability inquiries from action requests and validates required JSON schema
 * slots (organization_tools.input_schema_json) before allowing tool execution.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StructuredToolPlanner {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?:\\+?\\d[\\d\\s\\-]{7,14}\\d)");
    private static final Pattern REFERENCE_ID_PATTERN = Pattern.compile("(?:#[a-zA-Z0-9\\-_]{2,}|\\b[a-zA-Z]{2,5}[-_]?\\d{3,}\\b|\\b\\d{4,}\\b)");
    private static final Pattern DATE_PATTERN = Pattern.compile("\\b(?:\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?|today|tomorrow|monday|tuesday|wednesday|thursday|friday|saturday|sunday|next week)\\b", Pattern.CASE_INSENSITIVE);

    private final ObjectMapper objectMapper;

    public ToolPlanOutcome plan(
            String customerMessage,
            List<LlmChatMessage> history,
            List<OrganizationToolEntity> enabledTools) {
        if (customerMessage == null || customerMessage.isBlank() || enabledTools == null || enabledTools.isEmpty()) {
            return ToolPlanOutcome.none();
        }
        String lower = customerMessage.trim().toLowerCase();
        Optional<OrganizationToolEntity> matched = matchToolCandidate(lower, enabledTools);
        if (matched.isEmpty()) {
            return ToolPlanOutcome.none();
        }
        OrganizationToolEntity tool = matched.get();
        String combinedContext = buildSearchableUserContext(customerMessage, history);
        if (tool.getInputSchemaJson() == null || tool.getInputSchemaJson().isBlank()) {
            if (isReadTool(tool.getToolName()) && !hasExplicitReferenceId(combinedContext)) {
                String cleanTool = tool.getToolName().replace("_", " ");
                String followUp = "Before running `" + tool.getToolName()
                        + "`, politely ask the customer to provide their reference or confirmation number so we can look up their " + cleanTool + ".";
                return ToolPlanOutcome.askMissingSlot(tool, "reference_id", followUp);
            }
            return ToolPlanOutcome.execute(tool);
        }
        try {
            JsonNode schema = objectMapper.readTree(tool.getInputSchemaJson());
            JsonNode required = schema.path("required");
            JsonNode prompts = schema.path("prompts");
            if (required.isArray()) {
                for (JsonNode reqField : required) {
                    String slotName = reqField.asText("").trim();
                    if (slotName.isEmpty()) continue;
                    if (!isSlotSatisfied(slotName, combinedContext)) {
                        String friendlyLabel = prompts.has(slotName)
                                ? prompts.path(slotName).asText()
                                : slotName.replace("_", " ");
                        String followUp = "Before running `" + tool.getToolName()
                                + "`, politely ask the customer to provide their " + friendlyLabel + ".";
                        return ToolPlanOutcome.askMissingSlot(tool, slotName, followUp);
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("Invalid input_schema_json on tool {}: {}", tool.getToolName(), ex.getMessage());
        }
        return ToolPlanOutcome.execute(tool);
    }

    private static final java.util.Set<String> GENERIC_TOOL_VERBS = java.util.Set.of(
            "get", "check", "track", "fetch", "lookup", "list", "find", "view", "show",
            "process", "create", "submit", "update", "execute", "run", "do", "make", "manage"
    );

    private static final java.util.Set<String> GENERIC_QUERY_NOUNS = java.util.Set.of(
            "status", "detail", "details", "info", "information", "history", "record", "records", "request", "requests"
    );

    private static final java.util.Set<String> READ_TOOL_PREFIXES = java.util.Set.of(
            "get_", "check_", "track_", "fetch_", "lookup_", "list_", "find_", "view_"
    );

    private static final Pattern LEADING_FILLER_PATTERN = Pattern.compile(
            "^(?:(?:yeah|yes|yep|ok|okay|hi|hello|hey|sure|well|um|uh|please|so)[\\s,\\.!?:;-]+)+"
    );

    private boolean isReadTool(String toolName) {
        if (toolName == null) return false;
        String lower = toolName.toLowerCase();
        return READ_TOOL_PREFIXES.stream().anyMatch(lower::startsWith);
    }

    private boolean hasExplicitReferenceId(String text) {
        if (text == null || text.isBlank()) return false;
        return REFERENCE_ID_PATTERN.matcher(text).find()
                || EMAIL_PATTERN.matcher(text).find();
    }

    protected Optional<OrganizationToolEntity> matchToolCandidate(String lower, List<OrganizationToolEntity> enabledTools) {
        java.util.Set<String> messageTokens = tokenizeUnicode(lower);
        boolean hasExplicitId = lower.contains("#") || lower.matches(".*\\d{3,}.*");
        String strippedLower = LEADING_FILLER_PATTERN.matcher(lower).replaceFirst("");
        boolean isGeneralInquiry = strippedLower.startsWith("can i ")
                || strippedLower.startsWith("could i ")
                || strippedLower.startsWith("may i ")
                || strippedLower.startsWith("how do i ")
                || strippedLower.startsWith("do you ")
                || strippedLower.startsWith("what ")
                || strippedLower.startsWith("which ")
                || strippedLower.startsWith("is it possible");

        OrganizationToolEntity bestMatch = null;
        int bestScore = 0;

        for (OrganizationToolEntity tool : enabledTools) {
            String name = tool.getToolName().toLowerCase();
            String spacedName = name.replace("_", " ");
            boolean isReadTool = isReadTool(name);

            List<String> nameParts = java.util.Arrays.stream(name.split("_"))
                    .filter(p -> p.length() >= 3)
                    .toList();
            List<String> domainNouns = nameParts.stream()
                    .filter(p -> !GENERIC_TOOL_VERBS.contains(p) && !GENERIC_QUERY_NOUNS.contains(p))
                    .toList();
            if (domainNouns.isEmpty()) {
                continue;
            }

            boolean hasPossessiveToolRef = domainNouns.stream()
                    .anyMatch(noun -> lower.contains("my " + noun));
            if (isGeneralInquiry && !hasExplicitId && !hasPossessiveToolRef) {
                continue;
            }

            // 1. Exact tool phrase match
            if (lower.contains(spacedName) || lower.contains(name)) {
                return Optional.of(tool);
            }

            // 2. Metadata-driven noun + action/reference matching (zero hardcoded verticals)
            long matchedNouns = domainNouns.stream()
                    .filter(noun -> containsTokenOrStem(messageTokens, noun))
                    .count();
            if (matchedNouns == 0) {
                continue;
            }

            long matchedAllParts = nameParts.stream()
                    .filter(part -> containsTokenOrStem(messageTokens, part))
                    .count();
            boolean hasActionCue = matchedAllParts >= 2
                    || (nameParts.size() == 1 && matchedNouns == 1)
                    || (isReadTool && (hasExplicitId || hasPossessiveToolRef || messageTokens.contains("status") || messageTokens.contains("check") || messageTokens.contains("track")))
                    || (!isReadTool && (hasExplicitId || hasPossessiveToolRef || !isGeneralInquiry));

            if (hasActionCue) {
                int score = (int) (matchedNouns * 10 + matchedAllParts * 3 + (hasExplicitId ? 2 : 0));
                if (score > bestScore) {
                    bestScore = score;
                    bestMatch = tool;
                }
            }
        }
        return Optional.ofNullable(bestMatch);
    }

    private java.util.Set<String> tokenizeUnicode(String text) {
        return java.util.Arrays.stream(text.split("[^\\p{L}\\p{M}\\p{N}]+"))
                .filter(t -> t.length() >= 2)
                .collect(java.util.stream.Collectors.toSet());
    }

    private boolean containsTokenOrStem(java.util.Set<String> tokens, String target) {
        if (tokens.contains(target) || tokens.contains(target + "s") || tokens.contains(target + "es")
                || tokens.contains(target + "ed") || tokens.contains(target + "ing")) {
            return true;
        }
        return target.length() >= 4 && tokens.stream().anyMatch(t -> t.startsWith(target));
    }

    private boolean isSlotSatisfied(String slotName, String context) {
        String lowerSlot = slotName.toLowerCase();
        if (lowerSlot.contains("email")) {
            return EMAIL_PATTERN.matcher(context).find();
        }
        if (lowerSlot.contains("phone") || lowerSlot.contains("mobile")) {
            return PHONE_PATTERN.matcher(context).find();
        }
        if (lowerSlot.contains("date") || lowerSlot.contains("day") || lowerSlot.contains("time")) {
            return DATE_PATTERN.matcher(context).find();
        }
        if (lowerSlot.contains("id") || lowerSlot.contains("ref") || lowerSlot.contains("number") || lowerSlot.contains("code")) {
            return REFERENCE_ID_PATTERN.matcher(context).find();
        }
        // Generic slot fallback: check if the user explicitly provided a value mentioning the slot keyword
        return context.toLowerCase().contains(lowerSlot.replace("_", " "));
    }

    private String buildSearchableUserContext(String latestMessage, List<LlmChatMessage> history) {
        StringBuilder sb = new StringBuilder();
        if (history != null) {
            int start = Math.max(0, history.size() - 4);
            for (int i = start; i < history.size(); i++) {
                LlmChatMessage m = history.get(i);
                if ("user".equalsIgnoreCase(m.getRole()) && m.getContent() != null) {
                    sb.append(m.getContent()).append(' ');
                }
            }
        }
        sb.append(latestMessage);
        return sb.toString();
    }
}
