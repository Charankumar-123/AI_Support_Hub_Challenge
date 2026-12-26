package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.service.ChannelOutboundDispatcherService;
import com.supportplatform.core.modules.omnichannel.service.UnifiedCustomerIdentityService;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CallbackRequestDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CommunicationPreferencesDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CustomerCallbackRequest;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.CustomerResolutionFeedbackRequest;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.PublicTicketDetailDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.PublicTicketMessageDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.PublicTicketSummaryDto;
import com.supportplatform.core.modules.workspace.dto.CustomerPostCallDtos.TicketTrackSessionResponse;
import com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RouteTicketRequest;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketAttachmentDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UploadAttachmentRequestDto;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerIdentityEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.SlaPolicyEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCallbackRequestEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCategoryEntity;
import com.supportplatform.core.modules.workspace.entity.TicketCommentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerIdentityRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.SlaPolicyRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCallbackRequestRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCategoryRepository;
import com.supportplatform.core.modules.workspace.repository.TicketCommentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Customer-facing Flipkart-grade Resolution Center service:
 * Strict BOLA/IDOR enforcement via customer handle ownership, public-only comment filtering,
 * two-way follow-up replies, proof uploads, callback requests, and CSAT confirmation/reopen.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomerTicketPortalService {

    private final CustomerRepository customerRepository;
    private final TicketRepository ticketRepository;
    private final TicketCommentRepository commentRepository;
    private final TicketCategoryRepository categoryRepository;
    private final TenantUserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository messageRepository;
    private final SlaPolicyRepository slaPolicyRepository;
    private final TicketCallbackRequestRepository callbackRepository;
    private final TicketAttachmentService attachmentService;
    private final TicketHistoryService historyService;
    private final TicketAuditService auditService;
    private final CustomerPostCallNotificationService notificationService;
    private final AgentRoutingEngineService routingEngineService;

    @Autowired(required = false)
    private TicketAccessTokenService tokenService;
    @Autowired(required = false)
    private CustomerConsentService consentService;
    @Autowired(required = false)
    private DepartmentRepository departmentRepository;
    @Autowired(required = false)
    private CustomerIdentityRepository identityRepository;
    @Autowired(required = false)
    private UnifiedCustomerIdentityService unifiedIdentityService;
    @Autowired(required = false)
    private ChannelOutboundDispatcherService outboundDispatcher;

    @Value("${platform.security.otp-sandbox-preview-enabled:false}")
    private boolean otpSandboxPreviewEnabled;

    private static final SecureRandom OTP_RANDOM = new SecureRandom();

    private record OwnedTicket(CustomerEntity customer, TicketEntity ticket) {}

    @Transactional
    public Map<String, Object> requestTrackTicketOtp(String ticketNumber, String contactHandle) {
        OwnedTicket owned = requireOwnedTicket(contactHandle, ticketNumber);
        CustomerEntity customer = owned.customer();
        String handle = contactHandle.trim().toLowerCase();

        CustomerIdentityEntity identity = identityRepository != null
                ? identityRepository.findAllByExternalHandleIgnoreCase(handle).stream().findFirst()
                        .orElseGet(() -> identityRepository.save(CustomerIdentityEntity.builder()
                                .id(UUID.randomUUID())
                                .customerId(customer.getId())
                                .channelType(handle.contains("@") ? ChannelType.EMAIL.name() : ChannelType.WEB_TEXT_CHAT.name())
                                .externalHandle(handle)
                                .verificationLevel("UNVERIFIED")
                                .build()))
                : null;
        if (identity == null) {
            throw new ApiException("Identity repository unavailable.", HttpStatus.INTERNAL_SERVER_ERROR);
        }

        String otpCode = String.format("%06d", OTP_RANDOM.nextInt(1_000_000));
        Instant expiresAt = Instant.now().plus(5, ChronoUnit.MINUTES);
        identity.setOtpHash(sha256Hex(otpCode));
        identity.setOtpExpiresAt(expiresAt);
        identityRepository.save(identity);

        String targetEmail = handle.contains("@") ? handle
                : (customer.getPrimaryEmail() != null && customer.getPrimaryEmail().contains("@")
                        ? customer.getPrimaryEmail().trim() : null);
        String emailDeliveryStatus = "NOT_APPLICABLE";
        if (targetEmail != null && outboundDispatcher != null) {
            String subject = "[" + owned.ticket().getTicketNumber() + "] Your Support Portal Verification Code";
            String body = "Your 6-digit verification code for ticket " + owned.ticket().getTicketNumber()
                    + " is: " + otpCode + "\n\nThis code expires in 5 minutes.";
            emailDeliveryStatus = outboundDispatcher.sendEmail(targetEmail, subject, body).deliveryStatus();
        }

        Map<String, Object> resp = new java.util.LinkedHashMap<>();
        resp.put("otpSent", true);
        resp.put("ticketNumber", owned.ticket().getTicketNumber());
        resp.put("expiresAtUtc", expiresAt.toString());
        resp.put("emailDeliveryStatus", emailDeliveryStatus);
        if (otpSandboxPreviewEnabled) {
            resp.put("sandboxPreviewOtp", otpCode);
        }
        return resp;
    }

    @Transactional
    public TicketTrackSessionResponse verifyTrackTicketOtp(
            String ticketNumber, String contactHandle, String otpCode) {
        if (otpCode == null || otpCode.isBlank()) {
            throw new ApiException("6-digit OTP code is required.", HttpStatus.BAD_REQUEST);
        }
        OwnedTicket owned = requireOwnedTicket(contactHandle, ticketNumber);
        String handle = contactHandle.trim().toLowerCase();
        CustomerIdentityEntity identity = identityRepository != null
                ? identityRepository.findAllByExternalHandleIgnoreCase(handle).stream()
                        .filter(i -> i.getOtpHash() != null)
                        .findFirst()
                        .orElseThrow(() -> new ApiException("No active OTP challenge found. Request a new code.", HttpStatus.NOT_FOUND))
                : null;
        if (identity == null || identity.getOtpExpiresAt() == null || identity.getOtpExpiresAt().isBefore(Instant.now())) {
            throw new ApiException("OTP has expired. Please request a new verification code.", HttpStatus.BAD_REQUEST);
        }
        String providedHash = sha256Hex(otpCode.trim());
        if (!MessageDigest.isEqual(
                identity.getOtpHash().getBytes(StandardCharsets.UTF_8),
                providedHash.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException("Invalid OTP code.", HttpStatus.UNAUTHORIZED);
        }

        identity.setOtpHash(null);
        identity.setOtpExpiresAt(null);
        identity.setVerificationLevel("OTP_VERIFIED");
        identity.setVerifiedAt(Instant.now());
        identityRepository.save(identity);

        String trackingToken = tokenService != null
                ? tokenService.issueOtpSessionToken(owned.ticket().getId(), owned.customer().getId())
                : "session-verified";
        return TicketTrackSessionResponse.builder()
                .trackingToken(trackingToken)
                .expiresAtUtc(Instant.now().plus(6, ChronoUnit.HOURS).toString())
                .ticket(getMyTicketDetailByToken(trackingToken, owned.ticket().getTicketNumber()))
                .build();
    }

    @Transactional(readOnly = true)
    public PagedResponse<PublicTicketSummaryDto> listMyTicketsByToken(String trackToken, int page, int size) {
        if (tokenService == null) {
            throw new ApiException("Token service unavailable.", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        var validated = tokenService.requireValidToken(trackToken);
        CustomerEntity customer = customerRepository.findById(validated.customerId())
                .orElseThrow(() -> new ApiException("Customer not found.", HttpStatus.NOT_FOUND));
        return listTicketsForCustomer(customer, page, size);
    }

    @Transactional(readOnly = true)
    public PagedResponse<PublicTicketSummaryDto> listMyTicketsForCustomerId(UUID customerId, int page, int size) {
        CustomerEntity customer = customerRepository.findById(customerId)
                .orElseThrow(() -> new ApiException("Customer not found.", HttpStatus.NOT_FOUND));
        return listTicketsForCustomer(customer, page, size);
    }

    @Transactional
    public PublicTicketDetailDto getMyTicketDetailForCustomerId(UUID customerId, String ticketNumber) {
        TicketEntity ticket = ticketRepository.findByCustomerIdAndTicketNumberIgnoreCase(customerId, ticketNumber.trim())
                .orElseThrow(() -> new ApiException(
                        "Ticket '" + ticketNumber + "' was not found for this authenticated customer.",
                        HttpStatus.NOT_FOUND));
        if (tokenService == null) {
            throw new ApiException("Token service unavailable.", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        String sessionToken = tokenService.issueOtpSessionToken(ticket.getId(), customerId);
        return getMyTicketDetailByToken(sessionToken, ticket.getTicketNumber());
    }

    @Transactional(readOnly = true)
    public String mintCustomerSessionTrackToken(UUID customerId, String ticketNumber) {
        TicketEntity ticket = ticketRepository.findByCustomerIdAndTicketNumberIgnoreCase(customerId, ticketNumber.trim())
                .orElseThrow(() -> new ApiException("Ticket not found for authenticated customer.", HttpStatus.NOT_FOUND));
        if (tokenService == null) {
            throw new ApiException("Token service unavailable.", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        return tokenService.issueOtpSessionToken(ticket.getId(), customerId);
    }

    @Transactional(readOnly = true)
    public PagedResponse<PublicTicketSummaryDto> listMyTickets(String handle, int page, int size) {
        CustomerEntity customer = requireCustomerByHandle(handle);
        return listTicketsForCustomer(customer, page, size);
    }

    private PagedResponse<PublicTicketSummaryDto> listTicketsForCustomer(CustomerEntity customer, int page, int size) {
        PageRequest pageable = PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)));
        Page<TicketEntity> ticketPage = ticketRepository.findByCustomerIdOrderByCreatedAtDesc(customer.getId(), pageable);

        Set<UUID> agentIds = ticketPage.getContent().stream()
                .map(TicketEntity::getAssignedAgentId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());
        Map<UUID, String> agentNames = agentIds.isEmpty() ? Map.of() : userRepository.findAllById(agentIds).stream()
                .collect(Collectors.toMap(TenantUserEntity::getId, TenantUserEntity::getFullName));
        Map<String, String> catNames = categoryRepository.findAll().stream()
                .collect(Collectors.toMap(TicketCategoryEntity::getCode, TicketCategoryEntity::getName, (a, b) -> a));

        List<PublicTicketSummaryDto> items = ticketPage.getContent().stream().map(t -> {
            String catCode = t.getCategoryCode() != null ? t.getCategoryCode() : "GENERAL";
            int slaMins = resolveSlaResolutionMinutes(t.getPriority());
            Instant slaDue = computeSlaDueAt(t, slaMins);
            return PublicTicketSummaryDto.builder()
                    .id(t.getId())
                    .ticketNumber(t.getTicketNumber())
                    .subject(t.getSubject())
                    .status(t.getStatus())
                    .priority(t.getPriority())
                    .categoryName(catNames.getOrDefault(catCode, catCode))
                    .sourceChannel(t.getSourceChannel())
                    .assignedAgentName(t.getAssignedAgentId() != null ? agentNames.get(t.getAssignedAgentId()) : null)
                    .resolutionSummary(t.getResolutionSummary())
                    .slaDueAtUtc(slaDue != null ? slaDue.toString() : null)
                    .unreadUpdates(t.getCustomerUnreadUpdates() != null ? t.getCustomerUnreadUpdates() : 0)
                    .csatRating(t.getCsatRating())
                    .createdAtUtc(toIso(t.getCreatedAt()))
                    .updatedAtUtc(toIso(t.getUpdatedAt()))
                    .build();
        }).toList();

        return PagedResponse.of(ticketPage, items);
    }

    @Transactional
    public PublicTicketDetailDto getMyTicketDetailByToken(String trackToken, String ticketNumber) {
        OwnedTicket owned = requireOwnedTicketByToken(trackToken, ticketNumber);
        TicketEntity ticket = owned.ticket();
        if (ticket.getCustomerUnreadUpdates() != null && ticket.getCustomerUnreadUpdates() > 0) {
            ticket.setCustomerUnreadUpdates(0);
            ticket = ticketRepository.save(ticket);
        }
        return toPublicDetail(owned.customer(), ticket);
    }

    @Transactional
    public PublicTicketDetailDto getMyTicketDetail(String handle, String ticketNumber) {
        OwnedTicket owned = requireOwnedTicket(handle, ticketNumber);
        TicketEntity ticket = owned.ticket();
        if (ticket.getCustomerUnreadUpdates() != null && ticket.getCustomerUnreadUpdates() > 0) {
            ticket.setCustomerUnreadUpdates(0);
            ticket = ticketRepository.save(ticket);
        }
        return toPublicDetail(owned.customer(), ticket);
    }

    @Transactional
    public PublicTicketDetailDto submitCustomerReplyByToken(String trackToken, String ticketNumber, String message) {
        OwnedTicket owned = requireOwnedTicketByToken(trackToken, ticketNumber);
        return performCustomerReply(owned.customer(), owned.ticket(), message);
    }

    @Transactional
    public PublicTicketDetailDto submitCustomerReply(String handle, String ticketNumber, String message) {
        OwnedTicket owned = requireOwnedTicket(handle, ticketNumber);
        return performCustomerReply(owned.customer(), owned.ticket(), message);
    }

    private PublicTicketDetailDto performCustomerReply(CustomerEntity customer, TicketEntity ticket, String message) {
        if (message == null || message.isBlank()) {
            throw new ApiException("Reply message cannot be blank.", HttpStatus.BAD_REQUEST);
        }
        String trimmed = message.trim();
        Instant now = Instant.now();

        commentRepository.save(TicketCommentEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticket.getId())
                .authorId(customer.getId().toString())
                .authorRole("CUSTOMER")
                .authorName(customer.getFullName())
                .body(trimmed)
                .isInternal(false)
                .channelType("WEB_TICKET_PORTAL")
                .build());

        if (ticket.getConversationId() != null) {
            messageRepository.save(ConversationMessageEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(ticket.getConversationId())
                    .senderType("CUSTOMER")
                    .senderId(customer.getId().toString())
                    .senderName(customer.getFullName())
                    .channelType("WEB_TICKET_PORTAL")
                    .content(trimmed)
                    .build());
        }

        reopenOrResumeTicketForCustomerInput(ticket, customer, "Customer submitted follow-up reply", now);
        historyService.recordActivity(
                ticket.getId(), "CUSTOMER_FOLLOWUP", customerPrincipal(customer),
                "Customer replied via Ticket Portal", null);
        auditService.record(customerPrincipal(customer), "CUSTOMER_TICKET_REPLY", ticket.getTicketNumber(),
                "len=" + trimmed.length());

        ensureRoutedIfUnassigned(ticket);
        return toPublicDetail(customer, ticketRepository.save(ticket));
    }

    @Transactional
    public TicketAttachmentDto uploadCustomerAttachmentByToken(
            String trackToken, String ticketNumber, UploadAttachmentRequestDto req) {
        OwnedTicket owned = requireOwnedTicketByToken(trackToken, ticketNumber);
        return performAttachmentUpload(owned.customer(), owned.ticket(), req);
    }

    @Transactional
    public TicketAttachmentDto uploadCustomerAttachment(
            String handle, String ticketNumber, UploadAttachmentRequestDto req) {
        OwnedTicket owned = requireOwnedTicket(handle, ticketNumber);
        return performAttachmentUpload(owned.customer(), owned.ticket(), req);
    }

    private TicketAttachmentDto performAttachmentUpload(
            CustomerEntity customer, TicketEntity ticket, UploadAttachmentRequestDto req) {

        TicketAttachmentDto uploaded = attachmentService.uploadAttachment(
                customerPrincipal(customer), ticket.getId(), req);

        reopenOrResumeTicketForCustomerInput(
                ticket, customer, "Customer uploaded attachment: " + uploaded.getFileName(), Instant.now());
        ticketRepository.save(ticket);
        ensureRoutedIfUnassigned(ticket);
        return uploaded;
    }

    @Transactional
    public PublicTicketDetailDto requestCallbackByToken(
            String trackToken, String ticketNumber, CustomerCallbackRequest req) {
        OwnedTicket owned = requireOwnedTicketByToken(trackToken, ticketNumber);
        return performRequestCallback(owned.customer(), owned.ticket(), req);
    }

    @Transactional
    public PublicTicketDetailDto requestCallback(
            String handle, String ticketNumber, CustomerCallbackRequest req) {
        OwnedTicket owned = requireOwnedTicket(handle, ticketNumber);
        return performRequestCallback(owned.customer(), owned.ticket(), req);
    }

    private PublicTicketDetailDto performRequestCallback(
            CustomerEntity customer, TicketEntity ticket, CustomerCallbackRequest req) {

        String phone = (req != null && req.getCallbackPhone() != null && !req.getCallbackPhone().isBlank())
                ? req.getCallbackPhone().trim()
                : resolveHandle(customer);
        if (phone == null || phone.isBlank()) {
            throw new ApiException("A phone number or contact handle is required for callback.", HttpStatus.BAD_REQUEST);
        }
        String window = (req != null && req.getPreferredWindow() != null && !req.getPreferredWindow().isBlank())
                ? req.getPreferredWindow().trim().toUpperCase()
                : "ASAP";
        String notes = (req != null && req.getNotes() != null && !req.getNotes().isBlank())
                ? req.getNotes().trim()
                : null;

        callbackRepository.save(TicketCallbackRequestEntity.builder()
                .ticketId(ticket.getId())
                .customerId(customer.getId())
                .callbackPhone(phone)
                .preferredWindow(window)
                .notes(notes)
                .status("REQUESTED")
                .assignedAgentId(ticket.getAssignedAgentId())
                .build());

        commentRepository.save(TicketCommentEntity.builder()
                .id(UUID.randomUUID())
                .ticketId(ticket.getId())
                .authorId(customer.getId().toString())
                .authorRole("CUSTOMER")
                .authorName(customer.getFullName())
                .body("Callback requested on " + phone + " (" + window + ")" + (notes != null ? ": " + notes : ""))
                .isInternal(false)
                .channelType("CALLBACK_REQUEST")
                .build());

        reopenOrResumeTicketForCustomerInput(
                ticket, customer, "Customer requested callback (" + window + ")", Instant.now());
        historyService.recordActivity(
                ticket.getId(), "CALLBACK_REQUESTED", customerPrincipal(customer),
                "Callback requested on " + phone + " [" + window + "]", null);
        auditService.record(customerPrincipal(customer), "CUSTOMER_CALLBACK_REQUESTED",
                ticket.getTicketNumber(), "window=" + window);

        ensureRoutedIfUnassigned(ticket);
        return toPublicDetail(customer, ticketRepository.save(ticket));
    }

    @Transactional
    public PublicTicketDetailDto submitResolutionFeedbackByToken(
            String trackToken, String ticketNumber, CustomerResolutionFeedbackRequest req) {
        OwnedTicket owned = requireOwnedTicketByToken(trackToken, ticketNumber);
        return performResolutionFeedback(owned.customer(), owned.ticket(), req);
    }

    @Transactional
    public PublicTicketDetailDto submitResolutionFeedback(
            String handle, String ticketNumber, CustomerResolutionFeedbackRequest req) {
        OwnedTicket owned = requireOwnedTicket(handle, ticketNumber);
        return performResolutionFeedback(owned.customer(), owned.ticket(), req);
    }

    private PublicTicketDetailDto performResolutionFeedback(
            CustomerEntity customer, TicketEntity ticket, CustomerResolutionFeedbackRequest req) {
        if (req == null || req.getConfirmedResolved() == null) {
            throw new ApiException("confirmedResolved (true/false) is required.", HttpStatus.BAD_REQUEST);
        }
        Instant now = Instant.now();

        if (Boolean.TRUE.equals(req.getConfirmedResolved())) {
            String prev = ticket.getStatus();
            ticket.setStatus("CLOSED");
            if (ticket.getResolvedAt() == null) ticket.setResolvedAt(now);
            ticket.setClosedAt(now);
            ticket.setCustomerConfirmedClosedAt(now);
            ticket.setAgentUnreadCustomerReply(false);
            if (req.getCsatRating() != null) {
                if (req.getCsatRating() < 1 || req.getCsatRating() > 5) {
                    throw new ApiException("CSAT rating must be between 1 and 5.", HttpStatus.BAD_REQUEST);
                }
                ticket.setCsatRating(req.getCsatRating());
            }
            if (req.getFeedback() != null && !req.getFeedback().isBlank()) {
                ticket.setCsatFeedback(req.getFeedback().trim());
            }
            ticket.setUpdatedAt(now);
            historyService.recordStatusTransition(
                    ticket.getId(), prev, "CLOSED", customerPrincipal(customer),
                    "Customer confirmed issue resolved" + (ticket.getCsatRating() != null ? " (CSAT " + ticket.getCsatRating() + "/5)" : ""));
            historyService.recordActivity(
                    ticket.getId(), "CUSTOMER_CONFIRMED_CLOSE", customerPrincipal(customer),
                    "Customer confirmed resolution and closed ticket", null);
            auditService.record(customerPrincipal(customer), "TICKET_CUSTOMER_CLOSED",
                    ticket.getTicketNumber(), "csat=" + ticket.getCsatRating());
        } else {
            String prev = ticket.getStatus();
            ticket.setStatus("IN_PROGRESS");
            ticket.setResolvedAt(null);
            ticket.setClosedAt(null);
            ticket.setAgentUnreadCustomerReply(true);
            ticket.setLastCustomerReplyAt(now);
            ticket.setUpdatedAt(now);
            String reason = (req.getFeedback() != null && !req.getFeedback().isBlank())
                    ? req.getFeedback().trim()
                    : "Customer indicated issue is still unresolved and reopened ticket.";

            commentRepository.save(TicketCommentEntity.builder()
                    .id(UUID.randomUUID())
                    .ticketId(ticket.getId())
                    .authorId(customer.getId().toString())
                    .authorRole("CUSTOMER")
                    .authorName(customer.getFullName())
                    .body("Reopened Ticket: " + reason)
                    .isInternal(false)
                    .channelType("WEB_TICKET_PORTAL")
                    .build());

            historyService.recordStatusTransition(
                    ticket.getId(), prev, "IN_PROGRESS", customerPrincipal(customer), reason);
            historyService.recordActivity(
                    ticket.getId(), "TICKET_REOPENED", customerPrincipal(customer), reason, null);
            auditService.record(customerPrincipal(customer), "TICKET_CUSTOMER_REOPENED",
                    ticket.getTicketNumber(), reason);
            ensureRoutedIfUnassigned(ticket);
        }

        return toPublicDetail(customer, ticketRepository.save(ticket));
    }

    @Transactional(readOnly = true)
    public TicketAttachmentService.AttachmentDownloadData downloadOwnedAttachmentByToken(
            String trackToken, String ticketNumber, UUID attachmentId) {
        OwnedTicket owned = requireOwnedTicketByToken(trackToken, ticketNumber);
        return attachmentService.downloadAttachment(owned.ticket().getId(), attachmentId);
    }

    @Transactional(readOnly = true)
    public TicketAttachmentService.AttachmentDownloadData downloadOwnedAttachment(
            String handle, String ticketNumber, UUID attachmentId) {
        OwnedTicket owned = requireOwnedTicket(handle, ticketNumber);
        return attachmentService.downloadAttachment(owned.ticket().getId(), attachmentId);
    }

    @Transactional
    public CommunicationPreferencesDto updatePreferencesByToken(
            String trackToken, String ticketNumber, CommunicationPreferencesDto req) {
        OwnedTicket owned = requireOwnedTicketByToken(trackToken, ticketNumber);
        if (consentService == null) {
            throw new ApiException("Consent service unavailable.", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        return consentService.updatePreferences(owned.customer().getId(), req, "TRACK_TICKET_PORTAL");
    }

    private OwnedTicket requireOwnedTicketByToken(String trackToken, String ticketNumber) {
        if (tokenService == null) {
            throw new ApiException("Token service unavailable.", HttpStatus.INTERNAL_SERVER_ERROR);
        }
        var validated = tokenService.requireValidToken(trackToken);
        TicketEntity ticket = ticketRepository.findById(validated.ticketId())
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));
        if (ticketNumber != null && !ticketNumber.isBlank()
                && !ticket.getTicketNumber().equalsIgnoreCase(ticketNumber.trim())) {
            throw new ApiException("Tracking token does not match ticket number.", HttpStatus.FORBIDDEN);
        }
        CustomerEntity customer = customerRepository.findById(validated.customerId())
                .orElseThrow(() -> new ApiException("Customer profile not found.", HttpStatus.NOT_FOUND));
        return new OwnedTicket(customer, ticket);
    }

    private void reopenOrResumeTicketForCustomerInput(
            TicketEntity ticket, CustomerEntity customer, String reason, Instant now) {
        String prev = ticket.getStatus();
        if ("WAITING_FOR_CUSTOMER".equalsIgnoreCase(prev)
                || "RESOLVED".equalsIgnoreCase(prev)
                || "CLOSED".equalsIgnoreCase(prev)
                || "OPEN".equalsIgnoreCase(prev)
                || "NEW".equalsIgnoreCase(prev)) {
            ticket.setStatus("IN_PROGRESS");
            ticket.setResolvedAt(null);
            ticket.setClosedAt(null);
            historyService.recordStatusTransition(
                    ticket.getId(), prev, "IN_PROGRESS", customerPrincipal(customer), reason);
        }
        ticket.setAgentUnreadCustomerReply(true);
        ticket.setLastCustomerReplyAt(now);
        ticket.setUpdatedAt(now);
    }

    private void ensureRoutedIfUnassigned(TicketEntity ticket) {
        if (ticket.getAssignedAgentId() == null) {
            try {
                routingEngineService.assignTicket(
                        ticket.getId(),
                        new RouteTicketRequest("AUTO", null, null, "Auto-routed on customer post-call follow-up"),
                        null);
            } catch (Exception ex) {
                log.debug("Auto-route skipped for ticket {}: {}", ticket.getTicketNumber(), ex.getMessage());
            }
        }
    }

    private OwnedTicket requireOwnedTicket(String handle, String ticketNumber) {
        CustomerEntity customer = requireCustomerByHandle(handle);
        if (ticketNumber == null || ticketNumber.isBlank()) {
            throw new ApiException("ticketNumber is required.", HttpStatus.BAD_REQUEST);
        }
        TicketEntity ticket = ticketRepository
                .findByCustomerIdAndTicketNumberIgnoreCase(customer.getId(), ticketNumber.trim())
                .orElseThrow(() -> new ApiException(
                        "Ticket not found for your verified customer handle.", HttpStatus.NOT_FOUND));
        return new OwnedTicket(customer, ticket);
    }

    private CustomerEntity requireCustomerByHandle(String handle) {
        if (handle == null || handle.isBlank()) {
            throw new ApiException("Customer handle (phone/email) is required.", HttpStatus.BAD_REQUEST);
        }
        return customerRepository.findFirstByHandle(handle.trim())
                .orElseThrow(() -> new ApiException(
                        "No support profile found for handle: " + handle.trim(), HttpStatus.NOT_FOUND));
    }

    private PublicTicketDetailDto toPublicDetail(CustomerEntity customer, TicketEntity t) {
        String agentName = t.getAssignedAgentId() != null
                ? userRepository.findById(t.getAssignedAgentId()).map(TenantUserEntity::getFullName).orElse("Support Specialist")
                : null;
        ConversationEntity conv = t.getConversationId() != null
                ? conversationRepository.findById(t.getConversationId()).orElse(null)
                : null;
        String catCode = t.getCategoryCode() != null ? t.getCategoryCode() : "GENERAL";
        String catName = categoryRepository.findByCodeIgnoreCase(catCode)
                .map(TicketCategoryEntity::getName).orElse(catCode);
        int slaMins = resolveSlaResolutionMinutes(t.getPriority());
        Instant slaDue = computeSlaDueAt(t, slaMins);

        List<PublicTicketMessageDto> timeline = new ArrayList<>();
        Set<String> dedupeKeys = new HashSet<>();

        if (t.getConversationId() != null) {
            for (ConversationMessageEntity m : messageRepository.findByConversationIdOrderByCreatedAtAsc(t.getConversationId())) {
                String content = m.getContent() != null ? m.getContent().trim() : "";
                dedupeKeys.add(m.getSenderType() + "|" + content);
                timeline.add(PublicTicketMessageDto.builder()
                        .id(m.getId())
                        .source("CONVERSATION")
                        .senderType(m.getSenderType())
                        .senderName(m.getSenderName())
                        .content(content)
                        .createdAtUtc(toIso(m.getCreatedAt()))
                        .build());
            }
        }

        // Strict public filter: NEVER leak internal agent notes (isInternal == true) to customer portal
        for (TicketCommentEntity c : commentRepository.findByTicketIdOrderByCreatedAtAsc(t.getId())) {
            if (Boolean.TRUE.equals(c.getIsInternal())) {
                continue;
            }
            String senderType = "CUSTOMER".equalsIgnoreCase(c.getAuthorRole()) ? "CUSTOMER" : "AGENT";
            String content = c.getBody() != null ? c.getBody().trim() : "";
            if (!dedupeKeys.add(senderType + "|" + content)) {
                continue;
            }
            timeline.add(PublicTicketMessageDto.builder()
                    .id(c.getId())
                    .source("PUBLIC_COMMENT")
                    .senderType(senderType)
                    .senderName(c.getAuthorName())
                    .content(content)
                    .createdAtUtc(toIso(c.getCreatedAt()))
                    .build());
        }

        timeline.sort(Comparator.comparing(
                PublicTicketMessageDto::getCreatedAtUtc,
                Comparator.nullsLast(Comparator.naturalOrder())));

        List<CallbackRequestDto> callbacks = callbackRepository.findByTicketIdOrderByCreatedAtDesc(t.getId()).stream()
                .map(cb -> CallbackRequestDto.builder()
                        .id(cb.getId())
                        .callbackPhone(cb.getCallbackPhone())
                        .preferredWindow(cb.getPreferredWindow())
                        .notes(cb.getNotes())
                        .status(cb.getStatus())
                        .createdAtUtc(toIso(cb.getCreatedAt()))
                        .build())
                .toList();

        return PublicTicketDetailDto.builder()
                .id(t.getId())
                .ticketNumber(t.getTicketNumber())
                .subject(t.getSubject())
                .status(t.getStatus())
                .priority(t.getPriority())
                .categoryName(catName)
                .sourceChannel(t.getSourceChannel())
                .customerName(customer.getFullName())
                .customerHandle(resolveHandle(customer))
                .departmentName(departmentRepository != null && t.getDepartmentId() != null
                        ? departmentRepository.findById(t.getDepartmentId()).map(DepartmentEntity::getName).orElse("Customer Support")
                        : "Customer Support")
                .assignedAgentName(agentName)
                .conversationSummary(conv != null ? conv.getSummary() : null)
                .resolutionSummary(t.getResolutionSummary())
                .slaDueAtUtc(slaDue != null ? slaDue.toString() : null)
                .slaResolutionMinutes(slaMins)
                .csatRating(t.getCsatRating())
                .csatFeedback(t.getCsatFeedback())
                .timeline(timeline)
                .statusHistory(historyService.listStatusHistory(t.getId()))
                .attachments(attachmentService.listAttachments(t.getId()))
                .callbacks(callbacks)
                .notifications(notificationService.listNotifications(t.getId()))
                .preferences(consentService != null ? consentService.getPreferencesDto(customer.getId()) : null)
                .crossChannelHistory(unifiedIdentityService != null
                        ? unifiedIdentityService.buildUnifiedCustomerHistory(customer.getId()).getRecentInteractions()
                        : List.of())
                .createdAtUtc(toIso(t.getCreatedAt()))
                .updatedAtUtc(toIso(t.getUpdatedAt()))
                .resolvedAtUtc(toIso(t.getResolvedAt()))
                .closedAtUtc(toIso(t.getClosedAt()))
                .build();
    }

    private int resolveSlaResolutionMinutes(String priority) {
        return slaPolicyRepository.findByPriorityIgnoreCase(priority != null ? priority : "MEDIUM")
                .map(SlaPolicyEntity::getResolutionMinutes)
                .orElse(240);
    }

    private Instant computeSlaDueAt(TicketEntity t, int slaMinutes) {
        if (t.getSlaDueAt() != null) {
            return t.getSlaDueAt();
        }
        if (t.getCreatedAt() == null) {
            return null;
        }
        return t.getCreatedAt().plus(slaMinutes, ChronoUnit.MINUTES);
    }

    private AuthenticatedUserPrincipal customerPrincipal(CustomerEntity customer) {
        return AuthenticatedUserPrincipal.builder()
                .userId(customer.getId())
                .userScope("CUSTOMER")
                .fullName(customer.getFullName())
                .email(customer.getPrimaryEmail())
                .roles(List.of("CUSTOMER"))
                .functionalities(List.of())
                .entitlements(List.of())
                .build();
    }

    private String resolveHandle(CustomerEntity c) {
        if (c.getPrimaryPhone() != null && !c.getPrimaryPhone().isBlank()) return c.getPrimaryPhone();
        if (c.getPrimaryEmail() != null && !c.getPrimaryEmail().isBlank()) return c.getPrimaryEmail();
        return c.getInternalCode();
    }

    private String toIso(Instant i) {
        return i != null ? i.toString() : null;
    }

    private String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 failed", e);
        }
    }
}
