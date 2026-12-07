package com.supportplatform.ai.modules.orchestrator.tools;

import com.supportplatform.ai.modules.studio.entity.OrganizationToolEntity;

/**
 * Structured outcome of tool planning:
 * - NONE: answer directly from RAG/conversation without executing any tool.
 * - ASK_MISSING_SLOT: tool matched, but a required schema parameter is missing; ask the caller naturally first.
 * - EXECUTE: tool matched and all required slots are satisfied; ready for risk-gated execution.
 */
public record ToolPlanOutcome(
        Decision decision,
        OrganizationToolEntity tool,
        String missingSlotName,
        String slotFollowUpPrompt
) {
    public enum Decision {
        NONE,
        ASK_MISSING_SLOT,
        EXECUTE
    }

    public static ToolPlanOutcome none() {
        return new ToolPlanOutcome(Decision.NONE, null, null, null);
    }

    public static ToolPlanOutcome execute(OrganizationToolEntity tool) {
        return new ToolPlanOutcome(Decision.EXECUTE, tool, null, null);
    }

    public static ToolPlanOutcome askMissingSlot(OrganizationToolEntity tool, String slotName, String prompt) {
        return new ToolPlanOutcome(Decision.ASK_MISSING_SLOT, tool, slotName, prompt);
    }
}
