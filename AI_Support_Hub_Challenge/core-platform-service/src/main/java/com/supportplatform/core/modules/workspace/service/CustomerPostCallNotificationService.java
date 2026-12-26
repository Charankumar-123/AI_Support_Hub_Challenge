package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.modules.omnichannel.service.ChannelOutboundDispatcherService;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.OutboundNotificationDto;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.entity.TicketOutboundNotificationEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.TicketOutboundNotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Records and dispatches multi-channel customer follow-up alerts (Portal, Email, WhatsApp/SMS)
 * respecting customer consent opt-ins and embedding unguessable expiring tracking tokens.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerPostCallNotificationService {

    private final TicketOutboundNotificationRepository notificationRepository;
    private final CustomerRepository customerRepository;

    @Autowired(required = false)
    private CustomerConsentService consentService;
    @Autowired(required = false)
    private TicketAccessTokenService tokenService;
    @Autowired(required = false)
    private ChannelOutboundDispatcherService outboundDispatcher;
    @Autowired(required = false)
    private ConversationMessageRepository conversationMessageRepository;

    @Transactional
    public void notifyCustomerOnAgentUpdate(
            String tenantKey,
            TicketEntity ticket,
            String agentName,
            String messageBody,
            String eventType) {
        if (ticket == null) {
            return;
        }
        CustomerEntity customer = customerRepository.findById(ticket.getCustomerId()).orElse(null);
        if (customer == null) {
            return;
        }

        String safeTenant = (tenantKey != null && !tenantKey.isBlank()) ? tenantKey.trim() : "support";
        String tokenParam = "";
        if (tokenService != null) {
            String rawToken = tokenService.issueTrackingLinkToken(ticket.getId(), customer.getId());
            tokenParam = "&track=" + rawToken;
        }
        String trackingUrl = "/support/" + safeTenant + "?ticket=" + ticket.getTicketNumber() + "&tab=tickets" + tokenParam;
        String preview = truncate(messageBody, 240);
        String subject = "[" + ticket.getTicketNumber() + "] " + switch (eventType) {
            case "WAITING_FOR_CUSTOMER" -> "Action Needed: Specialist " + safeAgent(agentName) + " requested details";
            case "RESOLVED" -> "Your support ticket has been resolved — please confirm";
            default -> "New update from " + safeAgent(agentName);
        };

        String portalHandle = customer.getPrimaryPhone() != null && !customer.getPrimaryPhone().isBlank()
                ? customer.getPrimaryPhone()
                : (customer.getPrimaryEmail() != null ? customer.getPrimaryEmail() : customer.getInternalCode());

        // Always record live customer portal notification so user sees it immediately on My Tickets
        saveNotification(ticket, customer, "PORTAL_ALERT", portalHandle, subject, preview, trackingUrl, "DISPATCHED",
                "portal_" + UUID.randomUUID().toString().substring(0, 8));

        boolean emailPermitted = consentService == null || consentService.isOutboundChannelPermitted(customer.getId(), "EMAIL");
        if (customer.getPrimaryEmail() != null && !customer.getPrimaryEmail().isBlank() && emailPermitted) {
            String body = preview + "\n\nTrack your ticket securely & reply: " + trackingUrl;
            ChannelOutboundDispatcherService.DispatchResult res = null;
            if (outboundDispatcher != null) {
                res = ticket.getExternalThreadId() != null && !ticket.getExternalThreadId().isBlank()
                        ? outboundDispatcher.sendEmail(customer.getPrimaryEmail(), subject, body, ticket.getExternalThreadId())
                        : outboundDispatcher.sendEmail(customer.getPrimaryEmail(), subject, body);
            }
            if (res == null) {
                res = new ChannelOutboundDispatcherService.DispatchResult("QUEUED_SANDBOX", "notif_sandbox");
            }
            if (outboundDispatcher != null) {
                outboundDispatcher.recordDelivery(
                        ticket.getConversationId(), ticket.getId(), customer.getId(),
                        "EMAIL", outboundDispatcher.resolveEmailProviderName(),
                        customer.getPrimaryEmail(), null, res, null);
            }
            saveNotification(
                    ticket, customer, "EMAIL", customer.getPrimaryEmail(), subject, preview, trackingUrl,
                    res.deliveryStatus(), res.providerReference());
        }

        boolean waPermitted = consentService == null || consentService.isOutboundChannelPermitted(customer.getId(), "WHATSAPP");
        if (customer.getPrimaryPhone() != null && customer.getPrimaryPhone().trim().length() >= 8 && waPermitted) {
            String waMsg = subject + "\n" + preview + "\nTrack & reply: " + trackingUrl;
            Instant lastInboundAt = resolveLastWhatsAppInboundAt(ticket.getConversationId());
            ChannelOutboundDispatcherService.DispatchResult res = null;
            if (outboundDispatcher != null) {
                res = outboundDispatcher.sendWhatsAppWithWindowPolicy(
                        ticket.getConversationId(), ticket.getId(), customer.getId(),
                        customer.getPrimaryPhone(), waMsg, lastInboundAt);
                if (res == null) {
                    res = outboundDispatcher.sendWhatsApp(customer.getPrimaryPhone(), waMsg);
                }
            }
            if (res == null) {
                res = new ChannelOutboundDispatcherService.DispatchResult("QUEUED_SANDBOX", "notif_sandbox");
            }
            saveNotification(
                    ticket, customer, "WHATSAPP", customer.getPrimaryPhone(), subject, preview, trackingUrl,
                    res.deliveryStatus(), res.providerReference());
        }

        log.info("Queued post-call customer follow-up alerts: ticket={}, event={}, trackingUrl={}",
                ticket.getTicketNumber(), eventType, "/support/" + safeTenant + "?ticket=" + ticket.getTicketNumber() + "&tab=tickets");
    }

    @Transactional(readOnly = true)
    public List<OutboundNotificationDto> listNotifications(UUID ticketId) {
        return notificationRepository.findByTicketIdOrderByCreatedAtDesc(ticketId).stream()
                .map(n -> OutboundNotificationDto.builder()
                        .id(n.getId())
                        .channelType(n.getChannelType())
                        .recipientHandle(n.getRecipientHandle())
                        .subject(n.getSubject())
                        .messagePreview(n.getMessagePreview())
                        .trackingUrl(n.getTrackingUrl())
                        .deliveryStatus(n.getDeliveryStatus())
                        .createdAtUtc(n.getCreatedAt() != null ? n.getCreatedAt().toString() : null)
                        .build())
                .toList();
    }

    private void saveNotification(
            TicketEntity ticket,
            CustomerEntity customer,
            String channelType,
            String recipientHandle,
            String subject,
            String preview,
            String trackingUrl,
            String status,
            String providerRef) {
        notificationRepository.save(TicketOutboundNotificationEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticket.getId())
                .customerId(customer.getId())
                .channelType(channelType)
                .recipientHandle(recipientHandle != null ? recipientHandle : "customer")
                .subject(subject)
                .messagePreview(preview)
                .trackingUrl(trackingUrl)
                .deliveryStatus(status)
                .providerReference(providerRef != null ? providerRef : "notif_" + UUID.randomUUID().toString().substring(0, 8))
                .build());
    }

    private String safeAgent(String name) {
        return name != null && !name.isBlank() ? name : "Support Specialist";
    }

    private Instant resolveLastWhatsAppInboundAt(UUID conversationId) {
        if (conversationId == null || conversationMessageRepository == null) {
            return null;
        }
        return conversationMessageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                .filter(m -> "CUSTOMER".equalsIgnoreCase(m.getSenderType())
                        && "WHATSAPP".equalsIgnoreCase(m.getChannelType()))
                .map(ConversationMessageEntity::getCreatedAt)
                .filter(java.util.Objects::nonNull)
                .reduce((first, second) -> second)
                .orElse(null);
    }

    private String truncate(String s, int max) {
        if (s == null || s.isBlank()) return "Support team updated your ticket.";
        String clean = s.replaceAll("\\s+", " ").trim();
        return clean.length() <= max ? clean : clean.substring(0, max - 3) + "...";
    }
}
