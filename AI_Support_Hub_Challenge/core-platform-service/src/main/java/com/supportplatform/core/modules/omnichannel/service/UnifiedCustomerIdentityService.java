package com.supportplatform.core.modules.omnichannel.service;

import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CrossChannelInteractionDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.LinkedChannelIdentityDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.UnifiedCustomerHistoryDto;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerIdentityEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerIdentityRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationService;
import com.supportplatform.core.modules.workspace.service.CustomerConsentService;
import com.supportplatform.core.modules.workspace.service.TicketHistoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Unifies customer identities across Web Chat, Web Voice, PSTN Voice, WhatsApp, Email, and Mobile SDK,
 * and correlates cross-channel follow-ups to active existing tickets.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnifiedCustomerIdentityService {

    private static final Pattern TICKET_REF_PATTERN = Pattern.compile("\\b(TKT-\\d{4,8})\\b", Pattern.CASE_INSENSITIVE);
    private static final Set<String> ACTIVE_CORRELATION_STATUSES = Set.of(
            "NEW", "OPEN", "ASSIGNED", "IN_PROGRESS", "WAITING_FOR_CUSTOMER", "WAITING_FOR_APPROVAL");

    private final CustomerRepository customerRepository;
    private final CustomerIdentityRepository customerIdentityRepository;
    private final TicketRepository ticketRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;
    private final ConversationService conversationService;
    private final CustomerConsentService consentService;
    private final TicketHistoryService historyService;

    public record UnifiedCustomerResolution(
            UUID customerId,
            String verificationLevel,
            String normalizedHandle,
            boolean linkedExistingCustomer
    ) {}

    public String normalizeHandle(ChannelType channelType, String rawHandle) {
        if (rawHandle == null) {
            return "guest";
        }
        String clean = rawHandle.trim();
        if (clean.toLowerCase(Locale.ROOT).startsWith("whatsapp:")) {
            clean = clean.substring("whatsapp:".length()).trim();
        }
        if (clean.contains("@")) {
            return clean.toLowerCase(Locale.ROOT);
        }
        String noSpaces = clean.replaceAll("[\\s\\-()]+", "");
        if (noSpaces.matches("^\\+?\\d{8,15}$")) {
            return noSpaces;
        }
        return clean.toLowerCase(Locale.ROOT);
    }

    @Transactional
    public UnifiedCustomerResolution resolveOrLinkCustomer(NormalizedInboundMessage msg) {
        String normalizedHandle = normalizeHandle(msg.getChannelType(), msg.getSenderHandle());
        String channelName = msg.getChannelType().name();

        // 1. Exact channel + handle lookup
        Optional<CustomerIdentityEntity> exact = customerIdentityRepository
                .findByChannelTypeAndExternalHandle(channelName, normalizedHandle);
        if (exact.isPresent()) {
            CustomerIdentityEntity idEntity = exact.get();
            if (msg.isPreAuthenticatedSession() && "UNVERIFIED".equals(idEntity.getVerificationLevel())) {
                idEntity.setVerificationLevel("SESSION_VERIFIED");
                idEntity.setVerifiedAt(Instant.now());
                customerIdentityRepository.save(idEntity);
            }
            consentService.getOrInitEntity(idEntity.getCustomerId(), channelName);
            return new UnifiedCustomerResolution(idEntity.getCustomerId(), idEntity.getVerificationLevel(), normalizedHandle, false);
        }

        // 2. Cross-channel handle match across ANY previously used channel (e.g. Voice -> WhatsApp -> Web Chat)
        Optional<CustomerEntity> crossChannelCustomer = findCustomerAcrossChannels(normalizedHandle);

        // 3. Explicit ticket reference correlation on Email/WhatsApp/Chat if customer shares same email/phone
        if (crossChannelCustomer.isEmpty()) {
            Optional<String> ticketRef = extractTicketNumber(msg.getSubject(), msg.getNormalizedText());
            if (ticketRef.isPresent()) {
                Optional<TicketEntity> referenced = ticketRepository.findByTicketNumberIgnoreCase(ticketRef.get());
                if (referenced.isPresent()) {
                    Optional<CustomerEntity> ticketOwner = customerRepository.findById(referenced.get().getCustomerId());
                    if (ticketOwner.isPresent() && isSafeImplicitCorrelation(msg.getChannelType(), ticketOwner.get(), normalizedHandle)) {
                        crossChannelCustomer = ticketOwner;
                    }
                }
            }
        }

        String initialVerification = msg.isPreAuthenticatedSession()
                ? "SESSION_VERIFIED"
                : (msg.getChannelType() == ChannelType.EMAIL ? "EMAIL_VERIFIED" : "UNVERIFIED");

        if (crossChannelCustomer.isPresent()) {
            CustomerEntity existing = crossChannelCustomer.get();
            enrichCustomerContactFields(existing, normalizedHandle);
            customerRepository.save(existing);

            CustomerIdentityEntity linkedIdentity = customerIdentityRepository.save(CustomerIdentityEntity.builder()
                    .id(UUID.randomUUID())
                    .customerId(existing.getId())
                    .channelType(channelName)
                    .externalHandle(normalizedHandle)
                    .verificationLevel(initialVerification)
                    .build());
            consentService.getOrInitEntity(existing.getId(), channelName);
            log.info("Unified cross-channel identity linked: customerId={}, newChannel={}, handle={}",
                    existing.getId(), channelName, normalizedHandle);
            return new UnifiedCustomerResolution(
                    existing.getId(), linkedIdentity.getVerificationLevel(), normalizedHandle, true);
        }

        // 4. New customer creation
        boolean looksLikePhone = !normalizedHandle.contains("@") && normalizedHandle.matches("^\\+?\\d{8,15}$");
        CustomerEntity created = customerRepository.save(CustomerEntity.builder()
                .id(UUID.randomUUID())
                .internalCode("CUS-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase())
                .fullName(msg.getSenderName() != null && !msg.getSenderName().isBlank() ? msg.getSenderName().trim() : "Customer")
                .primaryPhone(looksLikePhone ? normalizedHandle : null)
                .primaryEmail(normalizedHandle.contains("@") ? normalizedHandle : null)
                .verificationStatus(initialVerification)
                .build());

        customerIdentityRepository.save(CustomerIdentityEntity.builder()
                .id(UUID.randomUUID())
                .customerId(created.getId())
                .channelType(channelName)
                .externalHandle(normalizedHandle)
                .verificationLevel(initialVerification)
                .build());
        consentService.getOrInitEntity(created.getId(), channelName);

        return new UnifiedCustomerResolution(created.getId(), initialVerification, normalizedHandle, false);
    }

    /**
     * Associates an incoming cross-channel interaction with a referenced ticket number (`TKT-xxxxx`)
     * or the customer's active ongoing support ticket so history stays unified across channels.
     */
    @Transactional
    public Optional<TicketEntity> correlateToExistingTicket(
            UUID customerId,
            UUID conversationId,
            ChannelType channelType,
            String subject,
            String messageText) {
        if (customerId == null || conversationId == null) {
            return Optional.empty();
        }
        Optional<String> ticketRef = extractTicketNumber(subject, messageText);
        Optional<TicketEntity> matched = Optional.empty();
        if (ticketRef.isPresent()) {
            matched = ticketRepository.findByCustomerIdAndTicketNumberIgnoreCase(customerId, ticketRef.get());
        }
        if (matched.isEmpty()) {
            matched = ticketRepository.findFirstByCustomerIdAndStatusInOrderByUpdatedAtDesc(
                    customerId, ACTIVE_CORRELATION_STATUSES);
        }

        matched.ifPresent(ticket -> {
            conversationService.ensureLinked(
                    ticket.getId(),
                    conversationId,
                    "CROSS_CHANNEL_" + channelType.name(),
                    null);
            Instant now = Instant.now();
            ticket.setAgentUnreadCustomerReply(true);
            ticket.setLastCustomerReplyAt(now);
            if ("WAITING_FOR_CUSTOMER".equalsIgnoreCase(ticket.getStatus())) {
                String prev = ticket.getStatus();
                ticket.setStatus("IN_PROGRESS");
                historyService.recordStatusTransition(
                        ticket.getId(), prev, "IN_PROGRESS", null,
                        "Customer followed up via " + channelType.name());
            }
            ticket.setUpdatedAt(now);
            ticketRepository.save(ticket);
            historyService.recordActivity(
                    ticket.getId(),
                    "CROSS_CHANNEL_CORRELATED",
                    null,
                    "Linked follow-up from " + channelType.name() + " to ticket " + ticket.getTicketNumber(),
                    null);
        });
        return matched;
    }

    @Transactional
    public void linkSecondaryIdentity(UUID customerId, ChannelType channelType, String handle, String verificationLevel) {
        String normalized = normalizeHandle(channelType, handle);
        if (customerIdentityRepository.findByChannelTypeAndExternalHandle(channelType.name(), normalized).isPresent()) {
            return;
        }
        CustomerEntity customer = customerRepository.findById(customerId).orElse(null);
        if (customer == null) {
            return;
        }
        enrichCustomerContactFields(customer, normalized);
        customerRepository.save(customer);
        customerIdentityRepository.save(CustomerIdentityEntity.builder()
                .id(UUID.randomUUID())
                .customerId(customerId)
                .channelType(channelType.name())
                .externalHandle(normalized)
                .verificationLevel(verificationLevel != null ? verificationLevel : "OTP_VERIFIED")
                .verifiedAt(Instant.now())
                .build());
    }

    @Transactional(readOnly = true)
    public UnifiedCustomerHistoryDto buildUnifiedCustomerHistory(UUID customerId) {
        CustomerEntity customer = customerRepository.findById(customerId).orElse(null);
        if (customer == null) {
            return null;
        }
        List<LinkedChannelIdentityDto> identities = customerIdentityRepository.findByCustomerIdOrderByCreatedAtAsc(customerId).stream()
                .map(id -> LinkedChannelIdentityDto.builder()
                        .channelType(id.getChannelType())
                        .externalHandle(id.getExternalHandle())
                        .verificationLevel(id.getVerificationLevel())
                        .verifiedAtUtc(id.getVerifiedAt() != null ? id.getVerifiedAt().toString() : null)
                        .build())
                .toList();

        List<ConversationEntity> conversations = conversationRepository
                .findAllByOrderByUpdatedAtDesc(PageRequest.of(0, 50)).getContent().stream()
                .filter(c -> customerId.equals(c.getCustomerId()))
                .limit(15)
                .toList();

        List<CrossChannelInteractionDto> interactions = conversations.stream()
                .map(c -> CrossChannelInteractionDto.builder()
                        .conversationId(c.getId())
                        .channelType(c.getChannelType())
                        .status(c.getStatus())
                        .ownershipState(c.getOwnershipState())
                        .summary(c.getSummary())
                        .messageCount((int) messageRepository.countByConversationId(c.getId()))
                        .updatedAtUtc(c.getUpdatedAt() != null ? c.getUpdatedAt().toString() : null)
                        .build())
                .toList();

        return UnifiedCustomerHistoryDto.builder()
                .customerId(customer.getId())
                .customerName(customer.getFullName())
                .primaryPhone(customer.getPrimaryPhone())
                .primaryEmail(customer.getPrimaryEmail())
                .verificationStatus(customer.getVerificationStatus())
                .linkedIdentities(identities)
                .preferences(consentService.getPreferencesDto(customerId))
                .recentInteractions(interactions)
                .build();
    }

    public Optional<String> extractTicketNumber(String subject, String text) {
        for (String candidate : List.of(subject == null ? "" : subject, text == null ? "" : text)) {
            Matcher m = TICKET_REF_PATTERN.matcher(candidate);
            if (m.find()) {
                return Optional.of(m.group(1).toUpperCase(Locale.ROOT));
            }
        }
        return Optional.empty();
    }

    private Optional<CustomerEntity> findCustomerAcrossChannels(String normalizedHandle) {
        List<CustomerIdentityEntity> matches = customerIdentityRepository.findAllByExternalHandleIgnoreCase(normalizedHandle);
        if (!matches.isEmpty()) {
            return customerRepository.findById(matches.get(0).getCustomerId());
        }
        return customerRepository.findFirstByHandle(normalizedHandle);
    }

    private boolean isSafeImplicitCorrelation(ChannelType channel, CustomerEntity owner, String handle) {
        if (handle.contains("@") && owner.getPrimaryEmail() != null) {
            return handle.equalsIgnoreCase(owner.getPrimaryEmail());
        }
        if (!handle.contains("@") && owner.getPrimaryPhone() != null) {
            return handle.equalsIgnoreCase(owner.getPrimaryPhone());
        }
        return channel == ChannelType.EMAIL && owner.getPrimaryEmail() == null;
    }

    private void enrichCustomerContactFields(CustomerEntity customer, String normalizedHandle) {
        if (normalizedHandle.contains("@") && (customer.getPrimaryEmail() == null || customer.getPrimaryEmail().isBlank())) {
            customer.setPrimaryEmail(normalizedHandle);
        } else if (!normalizedHandle.contains("@") && normalizedHandle.matches("^\\+?\\d{8,15}$")
                && (customer.getPrimaryPhone() == null || customer.getPrimaryPhone().isBlank())) {
            customer.setPrimaryPhone(normalizedHandle);
        }
    }
}
