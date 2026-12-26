package com.supportplatform.ai.modules.studio;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Ensures the default 'tenant_ecommerce_tenant' schema in ai_knowledge_db has
 * E-commerce tools enabled and a default E-commerce AI persona & return policy document.
 */
@Component
@Order(2)
@Slf4j
@RequiredArgsConstructor
public class EcommerceAiBootstrapRunner implements ApplicationRunner {

    private static final String ECOMMERCE_SCHEMA = "tenant_ecommerce_tenant";

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(ApplicationArguments args) {
        try {
            List<String> schemas = jdbcTemplate.queryForList(
                    "SELECT schema_name FROM information_schema.schemata WHERE schema_name = ?",
                    String.class, ECOMMERCE_SCHEMA);
            if (schemas.isEmpty()) {
                return;
            }
            seedAiAgentIfMissing();
            seedEcommerceTools();
            seedReturnPolicyKnowledgeIfMissing();
        } catch (Exception ex) {
            log.warn("Deferred E-commerce AI bootstrap for {}: {}", ECOMMERCE_SCHEMA, ex.getMessage());
        }
    }

    private void seedAiAgentIfMissing() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + ECOMMERCE_SCHEMA + "\".ai_agents", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        UUID agentId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO \"" + ECOMMERCE_SCHEMA + "\".ai_agents "
                        + "(id, name, persona_tone, default_language, active_version_number, is_active) "
                        + "VALUES (?, 'ModernStore Chatmerce AI', 'PROFESSIONAL_EMPATHETIC', 'en', 1, true)",
                agentId);
        jdbcTemplate.update(
                "INSERT INTO \"" + ECOMMERCE_SCHEMA + "\".ai_config_versions "
                        + "(id, ai_agent_id, version_number, model_provider, model_name, confidence_threshold, max_clarification_turns, system_instructions) "
                        + "VALUES (?, ?, 1, 'MULTI_PROVIDER_ROUTER', 'llama3.2:3b', 0.80, 2, ?)",
                UUID.randomUUID(),
                agentId,
                "You are ModernStore's helpful customer support assistant. Always use Verified Customer & Order Records when provided to give exact order statuses, tracking numbers, carriers, estimated delivery dates, item breakdowns, payment status, and return/refund eligibility.");
    }

    private void seedEcommerceTools() {
        var toolRows = jdbcTemplate.queryForList(
                "SELECT name, category, default_risk_level, requires_confirmation "
                        + "FROM public.tool_definitions WHERE category IN ('ECOMMERCE', 'GENERIC_SUPPORT')");
        for (var row : toolRows) {
            jdbcTemplate.update(
                    "INSERT INTO \"" + ECOMMERCE_SCHEMA + "\".organization_tools "
                            + "(id, tool_name, category, risk_level, requires_confirmation, is_enabled) "
                            + "VALUES (?, ?, ?, ?, ?, true) ON CONFLICT (tool_name) DO NOTHING",
                    UUID.randomUUID(),
                    row.get("name"),
                    row.get("category"),
                    row.get("default_risk_level"),
                    row.get("requires_confirmation"));
        }
    }

    private void seedReturnPolicyKnowledgeIfMissing() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM \"" + ECOMMERCE_SCHEMA + "\".knowledge_documents", Integer.class);
        if (count != null && count > 0) {
            return;
        }
        UUID docId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO \"" + ECOMMERCE_SCHEMA + "\".knowledge_documents "
                        + "(id, title, source_type, visibility_scope, status, active_version) "
                        + "VALUES (?, 'ModernStore Return, Refund & Shipping Policy', 'POLICY', 'PUBLIC_CUSTOMER', 'PUBLISHED', 1)",
                docId);
        jdbcTemplate.update(
                "INSERT INTO \"" + ECOMMERCE_SCHEMA + "\".knowledge_chunks "
                        + "(id, document_id, chunk_index, visibility_scope, content, token_count) "
                        + "VALUES (?, ?, 0, 'PUBLIC_CUSTOMER', ?, 95)",
                UUID.randomUUID(),
                docId,
                "ModernStore offers a 14-day return window from delivery for eligible items in original condition. "
                        + "Approved refunds are processed back to the original payment method within 3 to 5 business days. "
                        + "Customers can track live shipments using their order number or ask Support Chat directly.");
    }
}
