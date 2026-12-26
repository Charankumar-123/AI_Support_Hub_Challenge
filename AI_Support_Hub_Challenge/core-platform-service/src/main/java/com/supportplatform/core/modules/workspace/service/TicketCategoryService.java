package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketCategoryDto;
import com.supportplatform.core.modules.workspace.entity.TicketCategoryEntity;
import com.supportplatform.core.modules.workspace.repository.TicketCategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/**
 * Manages domain-agnostic ticket categories and smart inference when callers omit an explicit category.
 */
@Service
@RequiredArgsConstructor
public class TicketCategoryService {

    private static final List<Map.Entry<String, List<String>>> KEYWORD_RULES = List.of(
            Map.entry("BILLING", List.of("bill", "invoice", "payment", "refund", "charge", "price", "plan", "subscription", "credit", "పేమెంట్", "బిల్")),
            Map.entry("TECHNICAL", List.of("error", "bug", "crash", "slow", "login", "issue", "broken", "fail", "api", "connect", "సమస్య", "ఎర్రర్")),
            Map.entry("BOOKING", List.of("book", "appointment", "reservation", "reschedule", "room", "slot", "schedule", "బుకింగ్", "రూమ్")),
            Map.entry("DELIVERY", List.of("order", "deliver", "shipping", "dispatch", "track", "package", "return", "ఆర్డర్", "డెలివరీ")),
            Map.entry("ACCOUNT", List.of("account", "otp", "verify", "password", "profile", "access", "ఖాతా"))
    );

    private final TicketCategoryRepository categoryRepository;

    @Transactional(readOnly = true)
    public List<TicketCategoryDto> listActiveCategories() {
        return categoryRepository.findByIsActiveTrueOrderBySortOrderAscNameAsc().stream()
                .map(c -> TicketCategoryDto.builder()
                        .id(c.getId())
                        .code(c.getCode())
                        .name(c.getName())
                        .description(c.getDescription())
                        .defaultPriority(c.getDefaultPriority())
                        .build())
                .toList();
    }

    @Transactional(readOnly = true)
    public TicketCategoryEntity resolveCategory(String requestedCode, String subjectOrMessage) {
        if (requestedCode != null && !requestedCode.isBlank()) {
            var explicit = categoryRepository.findByCodeIgnoreCase(requestedCode.trim());
            if (explicit.isPresent()) {
                return explicit.get();
            }
        }
        String inferredCode = inferCategoryCode(subjectOrMessage);
        return categoryRepository.findByCodeIgnoreCase(inferredCode)
                .orElseGet(() -> categoryRepository.findByCodeIgnoreCase("GENERAL").orElse(null));
    }

    public String inferCategoryCode(String text) {
        if (text == null || text.isBlank()) {
            return "GENERAL";
        }
        String lower = text.toLowerCase();
        for (Map.Entry<String, List<String>> rule : KEYWORD_RULES) {
            for (String kw : rule.getValue()) {
                if (lower.contains(kw)) {
                    return rule.getKey();
                }
            }
        }
        return "GENERAL";
    }
}
