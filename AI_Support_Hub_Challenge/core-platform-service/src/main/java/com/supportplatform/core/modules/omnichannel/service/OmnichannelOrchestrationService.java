package com.supportplatform.core.modules.omnichannel.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.util.TenantIdentifierValidator;
import com.supportplatform.core.modules.omnichannel.ChannelType;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.FinalizeVoiceCallRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.InboundChannelRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.NormalizedInboundMessage;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OmnichannelReplyResponseDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OtpConfirmDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.OtpRequestDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.PublicChannelItemDto;
import com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.PublicOrganizationChannelsDto;
import com.supportplatform.core.modules.omnichannel.event.InboundCustomerMessageEvent;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterFactory;
import com.supportplatform.core.modules.omnichannel.strategy.ChannelAdapterStrategy;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.workspace.entity.ApprovalRequestEntity;
import com.supportplatform.core.modules.workspace.entity.ChannelConfigEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationMessageEntity;
import com.supportplatform.core.modules.workspace.entity.ConversationToolCallEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import com.supportplatform.core.modules.workspace.entity.CustomerIdentityEntity;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.ApprovalRequestRepository;
import com.supportplatform.core.modules.workspace.repository.ChannelConfigRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationMessageRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import com.supportplatform.core.modules.workspace.repository.ConversationToolCallRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerIdentityRepository;
import com.supportplatform.core.modules.workspace.repository.CustomerRepository;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import com.supportplatform.core.modules.workspace.service.ConversationWorkspaceService;
import com.supportplatform.core.modules.workspace.service.TicketManagementService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 100% JPA Repository-backed Omnichannel Orchestration Service.
 * TenantContextHolder is set by OmnichannelIngressController before
 * invoking @Transactional methods here.
 */
@Service
@Slf4j
public class OmnichannelOrchestrationService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final OrganizationRepository organizationRepository;
    private final ChannelAdapterFactory adapterFactory;
    private final ApplicationEventPublisher eventPublisher;
    private final ChannelConfigRepository channelConfigRepository;
    private final CustomerRepository customerRepository;
    private final CustomerIdentityRepository customerIdentityRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMessageRepository conversationMessageRepository;
    private final ConversationToolCallRepository conversationToolCallRepository;
    private final DepartmentRepository departmentRepository;
    private final TicketRepository ticketRepository;
    private final ApprovalRequestRepository approvalRequestRepository;
    private final AiOrchestratorHttpClient aiOrchestratorHttpClient;
    private final TransactionTemplate transactionTemplate;
    private final ConversationWorkspaceService conversationWorkspaceService;
    private final TicketManagementService ticketManagementService;
    private final com.supportplatform.core.modules.workspace.service.ConversationOwnershipService conversationOwnershipService;
    private final com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService agentRoutingEngineService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private UnifiedCustomerIdentityService unifiedCustomerIdentityService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.supportplatform.core.modules.workspace.service.TicketAccessTokenService ticketAccessTokenService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ChannelOutboundDispatcherService outboundDispatcher;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.supportplatform.core.modules.workspace.service.CustomerConsentService customerConsentService;

    public OmnichannelOrchestrationService(
            OrganizationRepository organizationRepository,
            ChannelAdapterFactory adapterFactory,
            ApplicationEventPublisher eventPublisher,
            ChannelConfigRepository channelConfigRepository,
            CustomerRepository customerRepository,
            CustomerIdentityRepository customerIdentityRepository,
            ConversationRepository conversationRepository,
            ConversationMessageRepository conversationMessageRepository,
            ConversationToolCallRepository conversationToolCallRepository,
            DepartmentRepository departmentRepository,
            TicketRepository ticketRepository,
            ApprovalRequestRepository approvalRequestRepository,
            AiOrchestratorHttpClient aiOrchestratorHttpClient,
            TransactionTemplate transactionTemplate,
            ConversationWorkspaceService conversationWorkspaceService) {
        this(organizationRepository, adapterFactory, eventPublisher, channelConfigRepository, customerRepository,
                customerIdentityRepository, conversationRepository, conversationMessageRepository,
                conversationToolCallRepository, departmentRepository, ticketRepository, approvalRequestRepository,
                aiOrchestratorHttpClient, transactionTemplate, conversationWorkspaceService, null);
    }

    @Autowired
    public OmnichannelOrchestrationService(
            OrganizationRepository organizationRepository,
            ChannelAdapterFactory adapterFactory,
            ApplicationEventPublisher eventPublisher,
            ChannelConfigRepository channelConfigRepository,
            CustomerRepository customerRepository,
            CustomerIdentityRepository customerIdentityRepository,
            ConversationRepository conversationRepository,
            ConversationMessageRepository conversationMessageRepository,
            ConversationToolCallRepository conversationToolCallRepository,
            DepartmentRepository departmentRepository,
            TicketRepository ticketRepository,
            ApprovalRequestRepository approvalRequestRepository,
            AiOrchestratorHttpClient aiOrchestratorHttpClient,
            TransactionTemplate transactionTemplate,
            ConversationWorkspaceService conversationWorkspaceService,
            TicketManagementService ticketManagementService,
            com.supportplatform.core.modules.workspace.service.ConversationOwnershipService conversationOwnershipService,
            com.supportplatform.core.modules.workspace.service.AgentRoutingEngineService agentRoutingEngineService) {
        this.organizationRepository = organizationRepository;
        this.adapterFactory = adapterFactory;
        this.eventPublisher = eventPublisher;
        this.channelConfigRepository = channelConfigRepository;
        this.customerRepository = customerRepository;
        this.customerIdentityRepository = customerIdentityRepository;
        this.conversationRepository = conversationRepository;
        this.conversationMessageRepository = conversationMessageRepository;
        this.conversationToolCallRepository = conversationToolCallRepository;
        this.departmentRepository = departmentRepository;
        this.ticketRepository = ticketRepository;
        this.approvalRequestRepository = approvalRequestRepository;
        this.aiOrchestratorHttpClient = aiOrchestratorHttpClient;
        this.transactionTemplate = transactionTemplate;
        this.conversationWorkspaceService = conversationWorkspaceService;
        this.ticketManagementService = ticketManagementService;
        this.conversationOwnershipService = conversationOwnershipService;
        this.agentRoutingEngineService = agentRoutingEngineService;
    }

    public OmnichannelOrchestrationService(
            OrganizationRepository organizationRepository,
            ChannelAdapterFactory adapterFactory,
            ApplicationEventPublisher eventPublisher,
            ChannelConfigRepository channelConfigRepository,
            CustomerRepository customerRepository,
            CustomerIdentityRepository customerIdentityRepository,
            ConversationRepository conversationRepository,
            ConversationMessageRepository conversationMessageRepository,
            ConversationToolCallRepository conversationToolCallRepository,
            DepartmentRepository departmentRepository,
            TicketRepository ticketRepository,
            ApprovalRequestRepository approvalRequestRepository,
            AiOrchestratorHttpClient aiOrchestratorHttpClient,
            TransactionTemplate transactionTemplate,
            ConversationWorkspaceService conversationWorkspaceService,
            TicketManagementService ticketManagementService) {
        this(organizationRepository, adapterFactory, eventPublisher, channelConfigRepository, customerRepository,
                customerIdentityRepository, conversationRepository, conversationMessageRepository,
                conversationToolCallRepository, departmentRepository, ticketRepository, approvalRequestRepository,
                aiOrchestratorHttpClient, transactionTemplate, conversationWorkspaceService, ticketManagementService,
                null, null);
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.supportplatform.core.modules.billing.service.TenantUsageAndQuotaService usageQuotaService;

    private static final int MAX_OTP_FAILED_ATTEMPTS = 5;
    private final Map<String, AtomicInteger> otpFailedAttempts = new ConcurrentHashMap<>();

    @Value("${platform.security.otp-sandbox-preview-enabled:false}")
    private boolean otpSandboxPreviewEnabled;

    @Transactional(readOnly = true)
    public OrganizationEntity resolveActiveOrg(String rawTenantKey) {
        String normalizedKey = TenantIdentifierValidator.normalizeAndValidateTenantKey(rawTenantKey);
        OrganizationEntity org = organizationRepository.findByTenantKey(normalizedKey)
                .orElseThrow(() -> new ApiException("Organization '" + normalizedKey + "' not found.",
                        HttpStatus.NOT_FOUND));
        if (!"ACTIVE".equalsIgnoreCase(org.getStatus())) {
            throw new ApiException("Organization support channels are currently unavailable.", HttpStatus.CONFLICT);
        }
        return org;
    }

    @Transactional(readOnly = true)
    public PublicOrganizationChannelsDto getPublicChannelConfig(OrganizationEntity org) {
        List<PublicChannelItemDto> channels = channelConfigRepository.findByIsEnabledTrueOrderByChannelTypeAsc()
                .stream()
                .map(c -> PublicChannelItemDto.builder()
                        .channelType(c.getChannelType())
                        .displayName(c.getDisplayName())
                        .providerName(c.getProviderName())
                        .endpointAddress(c.getEndpointAddress())
                        .welcomeMessage(c.getWelcomeMessage())
                        .build())
                .toList();

        return PublicOrganizationChannelsDto.builder()
                .tenantKey(org.getTenantKey())
                .organizationName(org.getName())
                .industryType(org.getIndustryType())
                .enabledChannels(channels)
                .build();
    }

    /**
     * Orchestrates an inbound omnichannel turn with strict transaction boundary
     * separation:
     * TX 1 (short): persist inbound customer message & read prior history
     * NO TX: invoke remote AI Orchestrator HTTP call (never holds a DB connection
     * open)
     * TX 2 (short): persist AI reply, risk actions, ticket/approval, and publish
     * domain event
     */
    public OmnichannelReplyResponseDto handleInboundMessage(
            OrganizationEntity org,
            ChannelType channelType,
            InboundChannelRequestDto rawRequest) {
        record PhaseOneData(
                String channelDisplayName,
                ChannelAdapterStrategy adapter,
                NormalizedInboundMessage msg,
                ResolvedCustomer customer,
                UUID conversationId,
                List<Map<String, String>> priorHistory,
                boolean aiAllowed) {
        }

        PhaseOneData phaseOne = transactionTemplate.execute(status -> {
            ChannelConfigEntity cfg = channelConfigRepository.findById(channelType.name())
                    .filter(c -> Boolean.TRUE.equals(c.getIsEnabled()))
                    .orElseThrow(() -> new ApiException(
                            "Channel '" + channelType + "' is currently disabled for " + org.getName() + ".",
                            HttpStatus.FORBIDDEN));

            ChannelAdapterStrategy adapter = adapterFactory.getAdapter(channelType);
            NormalizedInboundMessage msg = adapter.normalizeInbound(org.getTenantKey(), rawRequest);
            ResolvedCustomer customer = resolveOrCreateCustomer(msg);

            UUID conversationId = msg.getConversationId();
            ConversationEntity conversation;
            if (conversationId == null) {
                conversation = conversationRepository.save(ConversationEntity.builder()
                        .id(UUID.randomUUID())
                        .customerId(customer.customerId())
                        .channelType(channelType.name())
                        .status("OPEN")
                        .aiHandled(true)
                        .resolutionType("OPEN")
                        .sentiment("NEUTRAL")
                        .summary(msg.getSubject() != null ? msg.getSubject() : truncate(msg.getNormalizedText(), 220))
                        .build());
                conversationId = conversation.getId();
                if (usageQuotaService != null) {
                    usageQuotaService.recordConversationStarted(org.getId());
                }
            } else {
                conversation = conversationRepository.findById(conversationId)
                        .orElseGet(() -> conversationRepository.save(ConversationEntity.builder()
                                .id(UUID.randomUUID())
                                .customerId(customer.customerId())
                                .channelType(channelType.name())
                                .status("OPEN")
                                .aiHandled(true)
                                .resolutionType("OPEN")
                                .sentiment("NEUTRAL")
                                .summary(truncate(msg.getNormalizedText(), 220))
                                .build()));
                conversationId = conversation.getId();
            }

            List<Map<String, String>> priorHistory = conversationMessageRepository
                    .findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                    .map(m -> Map.of(
                            "role", "CUSTOMER".equalsIgnoreCase(m.getSenderType()) ? "user" : "assistant",
                            "content", m.getContent()))
                    .toList();

            conversationMessageRepository.save(ConversationMessageEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(conversationId)
                    .senderType("CUSTOMER")
                    .senderId(customer.customerId().toString())
                    .senderName(msg.getSenderName())
                    .channelType(channelType.name())
                    .content(msg.getNormalizedText())
                    .build());

            boolean aiAllowed = conversationOwnershipService == null
                    || conversationOwnershipService.isAiResponseAllowed(conversationId);

            return new PhaseOneData(cfg.getDisplayName(), adapter, msg, customer, conversationId, priorHistory, aiAllowed);
        });

        if (!phaseOne.aiAllowed()) {
            var ownership = conversationOwnershipService.getOrInitializeOwnership(phaseOne.conversationId());
            OmnichannelReplyResponseDto reply = OmnichannelReplyResponseDto.builder()
                    .conversationId(phaseOne.conversationId())
                    .customerId(phaseOne.customer().customerId())
                    .channelType(channelType.name())
                    .conversationState("HUMAN_TAKEOVER")
                    .ownershipState(ownership.getOwnershipState())
                    .activeAgentName(ownership.getActiveAgentName())
                    .estimatedWaitMinutes(ownership.getEstimatedWaitMinutes())
                    .verificationLevel(phaseOne.customer().verificationLevel())
                    .replyText("")
                    .voiceTtsPrompt("")
                    .timestampUtc(Instant.now().toString())
                    .build();
            reply.setChannelPayload(phaseOne.adapter().formatOutboundPayload(reply));
            return reply;
        }

        if (usageQuotaService != null) {
            usageQuotaService.recordAiTurn(org.getId(), Math.max(50, rawRequest.getMessage() != null ? rawRequest.getMessage().length() * 2L : 50L));
            if (channelType == ChannelType.WHATSAPP) {
                usageQuotaService.recordWhatsAppDispatch(org.getId());
            } else if (channelType == ChannelType.EMAIL) {
                usageQuotaService.recordEmailDispatch(org.getId());
            }
        }

        // Invoke Live AI Orchestrator OUTSIDE any database transaction
        var aiTurnOpt = aiOrchestratorHttpClient.orchestrateTurn(
                org.getTenantSchema(),
                phaseOne.conversationId(),
                phaseOne.msg().getNormalizedText(),
                phaseOne.msg().getSenderName(),
                channelType.name(),
                !"UNVERIFIED".equals(phaseOne.customer().verificationLevel()),
                phaseOne.priorHistory());

        OmnichannelReplyResponseDto finalReply = transactionTemplate.execute(status -> {
            UUID conversationId = phaseOne.conversationId();
            NormalizedInboundMessage msg = phaseOne.msg();
            ResolvedCustomer customer = phaseOne.customer();
            ChannelAdapterStrategy adapter = phaseOne.adapter();
            ConversationEntity conversation = conversationRepository.findById(conversationId)
                    .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));

            // Domain- & language-agnostic risk routing: driven exclusively by tenant tool
            // risk levels
            // and AI orchestrator signals (zero hardcoded vertical keywords).
            boolean isHighRisk = false;
            boolean isMediumRisk = false;
            boolean asksHuman = channelType == ChannelType.EMAIL;

            if (aiTurnOpt.isPresent()) {
                var aiTurn = aiTurnOpt.get();
                if (aiTurn.isRequiresSupervisorApproval())
                    isHighRisk = true;
                if (aiTurn.isRequiresHumanInvolvement())
                    asksHuman = true;
                if (aiTurn.getExecutedToolCall() != null) {
                    String toolRisk = aiTurn.getExecutedToolCall().getRiskLevel();
                    if ("HIGH".equalsIgnoreCase(toolRisk)) {
                        isHighRisk = true;
                    } else if ("MEDIUM".equalsIgnoreCase(toolRisk)) {
                        isMediumRisk = true;
                    }
                }
            }

            String conversationState = "AI_ACTIVE";
            String resolutionType = "RESOLVED_BY_AI";
            String replyText;
            UUID ticketId = null;
            String ticketNumber = null;
            UUID approvalId = null;

            // STRICT ACTION-DRIVEN TICKET RULE:
            // Tickets are raised ONLY when (1) a client workflow/tool action is executed,
            // OR
            // (2) human involvement / Supervisor approval is required. Pure Q&A -> NO
            // ticket created.
            if (isHighRisk) {
                if ("UNVERIFIED".equals(customer.verificationLevel())) {
                    conversationState = "AWAITING_VERIFICATION";
                    resolutionType = "OPEN";
                    replyText = "For your security, please verify your identity with a one-time OTP before I submit this high-risk request for supervisor approval.";
                } else {
                    conversationState = "AWAITING_HUMAN_APPROVAL";
                    resolutionType = "ESCALATED_TO_HUMAN";
                    TicketEntity tkt = createSupportTicket(customer.customerId(), conversationId,
                            "HIGH", "WAITING_FOR_APPROVAL",
                            "High-Risk Action Approval: " + truncate(msg.getNormalizedText(), 120));
                    ticketId = tkt.getId();
                    ticketNumber = tkt.getTicketNumber();
                    String toolName = aiTurnOpt.map(AiOrchestratorHttpClient.AiTurnResult::getExecutedToolCall)
                            .map(AiOrchestratorHttpClient.ToolCallResult::getToolName)
                            .orElse("supervisor_review_action");
                    ApprovalRequestEntity approval = approvalRequestRepository.save(ApprovalRequestEntity.builder()
                            .id(UUID.randomUUID())
                            .ticketId(ticketId)
                            .conversationId(conversationId)
                            .customerId(customer.customerId())
                            .toolName(toolName)
                            .riskLevel("HIGH")
                            .actionSummary("Customer requested high-risk action via " + channelType.name() + ": "
                                    + truncate(msg.getNormalizedText(), 220))
                            .sanitizedPayload("{\"channel\":\"" + channelType.name() + "\",\"handle\":\""
                                    + msg.getSenderHandle() + "\"}")
                            .status("PENDING")
                            .build());
                    approvalId = approval.getId();
                    recordToolCall(conversationId, ticketId, toolName, "HIGH", "PENDING_APPROVAL",
                            "{\"channel\":\"" + channelType.name() + "\"}",
                            "{\"ticketNumber\":\"" + ticketNumber + "\",\"approvalId\":\"" + approvalId + "\"}", 45);
                    replyText = "I have submitted your request under ticket " + ticketNumber
                            + " for immediate Supervisor approval. You will be notified as soon as it is approved.";
                }
            } else if (isMediumRisk) {
                if ("UNVERIFIED".equals(customer.verificationLevel())) {
                    conversationState = "AWAITING_VERIFICATION";
                    resolutionType = "OPEN";
                    replyText = "I can help with that right away. First, please complete quick OTP verification so I can verify ownership of your account.";
                } else {
                    conversationState = "ACTION_EXECUTED";
                    resolutionType = "ACTION_COMPLETED";
                    String toolName = aiTurnOpt.map(AiOrchestratorHttpClient.AiTurnResult::getExecutedToolCall)
                            .map(AiOrchestratorHttpClient.ToolCallResult::getToolName)
                            .orElse("tenant_workflow_action");
                    TicketEntity tkt = createSupportTicket(customer.customerId(), conversationId,
                            "MEDIUM", "IN_PROGRESS",
                            "Workflow Action (" + toolName + "): " + truncate(msg.getNormalizedText(), 110));
                    ticketId = tkt.getId();
                    ticketNumber = tkt.getTicketNumber();
                    recordToolCall(conversationId, ticketId, toolName, "MEDIUM", "SUCCEEDED",
                            "{\"channel\":\"" + channelType.name() + "\",\"verified\":true}",
                            "{\"ticketNumber\":\"" + ticketNumber + "\",\"status\":\"EXECUTED\"}", 38);
                    replyText = aiTurnOpt.map(AiOrchestratorHttpClient.AiTurnResult::getReplyText)
                            .filter(s -> !s.isBlank())
                            .orElse("Your identity is verified (" + customer.verificationLevel()
                                    + "). I executed `" + toolName + "` and created tracking ticket " + ticketNumber
                                    + ".");
                }
            } else if (asksHuman || isExplicitHumanRequestText(msg.getNormalizedText())) {
                conversationState = "HUMAN_TAKEOVER";
                resolutionType = "ESCALATED_TO_HUMAN";
                TicketEntity tkt = createSupportTicket(customer.customerId(), conversationId,
                        "HIGH", "NEW",
                        msg.getSubject() != null ? msg.getSubject()
                                : "Escalated " + channelType.name() + ": " + truncate(msg.getNormalizedText(), 120));
                ticketId = tkt.getId();
                ticketNumber = tkt.getTicketNumber();
                conversation.setAiHandled(false);
                conversation.setOwnershipState("HUMAN_REQUESTED");
                int estimatedWait = 3;
                if (conversationOwnershipService != null) {
                    var ownershipDto = conversationOwnershipService.requestHumanHandoff(
                            conversationId,
                            "Customer requested human specialist via " + channelType.name(),
                            conversation.getSummary(),
                            tkt.getCategoryCode(),
                            tkt.getPriority(),
                            null);
                    estimatedWait = ownershipDto.getEstimatedWaitMinutes();
                }
                String baseReply = aiTurnOpt.map(AiOrchestratorHttpClient.AiTurnResult::getReplyText)
                        .filter(s -> !s.isBlank())
                        .orElse("Certainly. Please wait while I connect you to our support team under ticket " + ticketNumber + ".");
                replyText = estimatedWait > 1
                        ? baseReply + " Estimated specialist wait time is ~" + estimatedWait + " minutes; you will receive live updates here or a callback."
                        : baseReply;
            } else if (aiTurnOpt.isPresent() && aiTurnOpt.get().isActionTriggered()
                    && aiTurnOpt.get().getExecutedToolCall() != null) {
                var tc = aiTurnOpt.get().getExecutedToolCall();
                conversationState = "ACTION_EXECUTED";
                resolutionType = "ACTION_COMPLETED";
                TicketEntity tkt = createSupportTicket(customer.customerId(), conversationId,
                        "LOW", "RESOLVED",
                        "Tool Action (" + tc.getToolName() + "): " + truncate(msg.getNormalizedText(), 110));
                ticketId = tkt.getId();
                ticketNumber = tkt.getTicketNumber();
                recordToolCall(conversationId, ticketId, tc.getToolName(), tc.getRiskLevel(), tc.getStatus(),
                        tc.getSanitizedInput(), tc.getVerifiedOutput(), tc.getLatencyMs());
                replyText = aiTurnOpt.get().getReplyText();
            } else {
                // Pure Q&A -> Resolved directly by AI, ZERO tickets created!
                resolutionType = "RESOLVED_BY_AI";
                replyText = aiTurnOpt.map(AiOrchestratorHttpClient.AiTurnResult::getReplyText)
                        .filter(s -> !s.isBlank())
                        .orElse("Thanks for reaching out to " + org.getName() + " via " + phaseOne.channelDisplayName()
                                + ". I can answer your questions, assist with supported account actions, or connect you with a human specialist anytime.");
            }

            // Update Conversation rolling summary, detected intent, sentiment, and
            // resolution type
            if (aiTurnOpt.isPresent()) {
                var aiTurn = aiTurnOpt.get();
                conversation.setDetectedIntent(aiTurn.getDetectedIntent());
                conversation.setSentiment(aiTurn.getSentiment());
                if (aiTurn.getRollingSummary() != null && !aiTurn.getRollingSummary().isBlank()) {
                    conversation.setSummary(aiTurn.getRollingSummary());
                }
            } else {
                conversation.setDetectedIntent(isHighRisk ? "SUPERVISOR_APPROVAL_REQUEST"
                        : (isMediumRisk ? "WORKFLOW_ACTION" : (asksHuman ? "HUMAN_ESCALATION" : "GENERAL_INQUIRY")));
                conversation.setSummary(msg.getSenderName() + " via " + channelType.name() + ": "
                        + truncate(msg.getNormalizedText(), 160));
            }
            conversation.setResolutionType(resolutionType);
            conversationRepository.save(conversation);

            if (ticketId == null && unifiedCustomerIdentityService != null) {
                var correlated = unifiedCustomerIdentityService.correlateToExistingTicket(
                        customer.customerId(), conversationId, channelType, msg.getSubject(), msg.getNormalizedText());
                if (correlated.isPresent()) {
                    ticketId = correlated.get().getId();
                    ticketNumber = correlated.get().getTicketNumber();
                }
            }

            String trackingToken = null;
            if (ticketId != null && ticketAccessTokenService != null) {
                trackingToken = ticketAccessTokenService.issueTrackingLinkToken(ticketId, customer.customerId());
            }

            String aiMetaJson = null;
            if (aiTurnOpt.isPresent()) {
                var turn = aiTurnOpt.get();
                if ((turn.getSourcesUsed() != null && !turn.getSourcesUsed().isEmpty())
                        || turn.getConfidenceScore() != null) {
                    try {
                        Map<String, Object> meta = new LinkedHashMap<>();
                        if (turn.getSourcesUsed() != null && !turn.getSourcesUsed().isEmpty()) {
                            meta.put("sources", turn.getSourcesUsed());
                        }
                        if (turn.getConfidenceScore() != null) {
                            meta.put("confidenceScore", turn.getConfidenceScore());
                        }
                        aiMetaJson = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(meta);
                    } catch (Exception ignored) {}
                }
            }

            conversationMessageRepository.save(ConversationMessageEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(conversationId)
                    .senderType("AI")
                    .senderName(org.getName() + " AI Assistant")
                    .channelType(channelType.name())
                    .content(replyText)
                    .metadataJson(aiMetaJson)
                    .build());

            OmnichannelReplyResponseDto reply = OmnichannelReplyResponseDto.builder()
                    .conversationId(conversationId)
                    .customerId(customer.customerId())
                    .ticketId(ticketId)
                    .ticketNumber(ticketNumber)
                    .trackingToken(trackingToken)
                    .approvalRequestId(approvalId)
                    .channelType(channelType.name())
                    .conversationState(conversationState)
                    .ownershipState(conversation.getOwnershipState() != null ? conversation.getOwnershipState() : "AI_ACTIVE")
                    .verificationLevel(customer.verificationLevel())
                    .replyText(replyText)
                    .voiceTtsPrompt(replyText)
                    .timestampUtc(Instant.now().toString())
                    .build();
            reply.setChannelPayload(adapter.formatOutboundPayload(reply));

            eventPublisher.publishEvent(new InboundCustomerMessageEvent(
                    org.getTenantSchema(), channelType, conversationId, customer.customerId(), ticketId,
                    conversationState, Instant.now()));
            return reply;
        });

        if (channelType == ChannelType.EMAIL && finalReply != null) {
            dispatchInboundEmailReply(org, phaseOne.msg(), finalReply);
        }
        return finalReply;
    }

    private void dispatchInboundEmailReply(
            OrganizationEntity org,
            NormalizedInboundMessage msg,
            OmnichannelReplyResponseDto reply) {
        if (outboundDispatcher == null || reply.getReplyText() == null || reply.getReplyText().isBlank()) {
            return;
        }
        String recipient = msg.getSenderHandle();
        if (recipient == null || !recipient.contains("@")) {
            return;
        }
        if (customerConsentService != null
                && !customerConsentService.isOutboundChannelPermitted(reply.getCustomerId(), "EMAIL")) {
            return;
        }
        String rawSubject = (msg.getSubject() != null && !msg.getSubject().isBlank())
                ? msg.getSubject().trim()
                : "Support Inquiry";
        String ticketPrefix = reply.getTicketNumber() != null ? "[" + reply.getTicketNumber() + "] " : "";
        boolean alreadyHasRef = reply.getTicketNumber() != null
                && rawSubject.toUpperCase().contains(reply.getTicketNumber().toUpperCase());
        String subject = alreadyHasRef
                ? (rawSubject.toLowerCase().startsWith("re:") ? rawSubject : "Re: " + rawSubject)
                : ticketPrefix + "Re: " + rawSubject;
        StringBuilder body = new StringBuilder(reply.getReplyText());
        if (reply.getTicketNumber() != null && reply.getTrackingToken() != null) {
            body.append("\n\nTrack your ticket (")
                    .append(reply.getTicketNumber())
                    .append(") & view updates: /support/")
                    .append(org.getTenantKey())
                    .append("?ticket=")
                    .append(reply.getTicketNumber())
                    .append("&tab=tickets&track=")
                    .append(reply.getTrackingToken());
        }
        String inReplyTo = reply.getTicketId() != null
                ? ticketRepository.findById(reply.getTicketId()).map(TicketEntity::getExternalThreadId).orElse(null)
                : null;
        var dispatch = (inReplyTo != null && !inReplyTo.isBlank())
                ? outboundDispatcher.sendEmail(recipient, subject, body.toString(), inReplyTo)
                : outboundDispatcher.sendEmail(recipient, subject, body.toString());
        outboundDispatcher.recordDelivery(
                reply.getConversationId(),
                reply.getTicketId(),
                reply.getCustomerId(),
                "EMAIL",
                outboundDispatcher.resolveEmailProviderName(),
                recipient,
                null,
                dispatch,
                Instant.now());
        log.info("Email support reply dispatched: recipient={}, ticket={}, status={}",
                recipient, reply.getTicketNumber(), dispatch.deliveryStatus());
    }

    /**
     * Async-friendly persistence for streamed voice turns:
     * voice-streaming-service streams LLM -> TTS with zero DB blocking, then calls
     * this
     * endpoint asynchronously to persist the Q&A transcript, summary, tool calls,
     * and action tickets.
     */
    @Transactional
    public Map<String, Object> recordStreamedVoiceTurn(
            OrganizationEntity org,
            com.supportplatform.core.modules.omnichannel.dto.OmnichannelDtos.RecordStreamedVoiceTurnRequestDto req) {
        String senderHandle = req.getSenderHandle() != null && !req.getSenderHandle().isBlank()
                ? req.getSenderHandle().trim()
                : "voice_caller";
        String senderName = req.getSenderName() != null && !req.getSenderName().isBlank()
                ? req.getSenderName().trim()
                : "Voice Caller";
        String customerMessage = req.getCustomerMessage() != null ? req.getCustomerMessage() : "";
        String aiReply = req.getAiReply() != null ? req.getAiReply() : "";
        String detectedIntent = req.getDetectedIntent() != null && !req.getDetectedIntent().isBlank()
                ? req.getDetectedIntent()
                : "GENERAL_FAQ";
        String sentiment = req.getSentiment() != null && !req.getSentiment().isBlank()
                ? req.getSentiment()
                : "NEUTRAL";
        String resolutionType = req.getResolutionType() != null && !req.getResolutionType().isBlank()
                ? req.getResolutionType()
                : "RESOLVED_BY_AI";
        String rollingSummary = req.getRollingSummary() != null ? req.getRollingSummary() : "";
        boolean actionTriggered = Boolean.TRUE.equals(req.getActionTriggered());
        boolean requiresHuman = Boolean.TRUE.equals(req.getRequiresHumanInvolvement());
        String rawConvId = req.getConversationId() != null ? req.getConversationId() : "";

        ResolvedCustomer customer = resolveOrCreateCustomer(NormalizedInboundMessage.builder()
                .tenantKey(org.getTenantKey())
                .channelType(ChannelType.WEB_VOICE_CHAT)
                .senderHandle(senderHandle)
                .senderName(senderName)
                .normalizedText(customerMessage)
                .preAuthenticatedSession(false)
                .build());

        ConversationEntity conversation = null;
        if (!rawConvId.isBlank() && !"null".equalsIgnoreCase(rawConvId)) {
            try {
                conversation = conversationRepository.findById(UUID.fromString(rawConvId)).orElse(null);
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (conversation == null) {
            conversation = conversationRepository.save(ConversationEntity.builder()
                    .id(UUID.randomUUID())
                    .customerId(customer.customerId())
                    .channelType(ChannelType.WEB_VOICE_CHAT.name())
                    .status("OPEN")
                    .aiHandled(!requiresHuman)
                    .resolutionType(resolutionType)
                    .sentiment(sentiment)
                    .detectedIntent(detectedIntent)
                    .summary(!rollingSummary.isBlank() ? rollingSummary : truncate(customerMessage, 200))
                    .build());
        } else {
            conversation.setDetectedIntent(detectedIntent);
            conversation.setSentiment(sentiment);
            conversation.setResolutionType(resolutionType);
            if (!rollingSummary.isBlank()) {
                conversation.setSummary(rollingSummary);
            }
            if (requiresHuman) {
                conversation.setAiHandled(false);
            }
            conversation = conversationRepository.save(conversation);
        }

        UUID convId = conversation.getId();
        boolean aiAllowed = conversationOwnershipService == null
                || conversationOwnershipService.isAiResponseAllowed(convId);
        if (!customerMessage.isBlank()) {
            conversationMessageRepository.save(ConversationMessageEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(convId)
                    .senderType("CUSTOMER")
                    .senderId(customer.customerId().toString())
                    .senderName(senderName)
                    .channelType(ChannelType.WEB_VOICE_CHAT.name())
                    .content(customerMessage)
                    .build());
        }
        if (aiAllowed && !aiReply.isBlank()) {
            conversationMessageRepository.save(ConversationMessageEntity.builder()
                    .id(UUID.randomUUID())
                    .conversationId(convId)
                    .senderType("AI")
                    .senderName(org.getName() + " AI Assistant")
                    .channelType(ChannelType.WEB_VOICE_CHAT.name())
                    .content(aiReply)
                    .build());
        }

        String ticketNumber = ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(convId)
                .map(TicketEntity::getTicketNumber)
                .orElse(null);
        if (ticketNumber == null && (actionTriggered || requiresHuman)) {
            String priority = requiresHuman ? "HIGH" : "MEDIUM";
            String status = requiresHuman ? "NEW" : "IN_PROGRESS";
            TicketEntity ticket = createSupportTicket(
                    customer.customerId(), convId, priority, status,
                    (requiresHuman ? "Voice Escalation: " : "Voice Action: ") + truncate(customerMessage, 110));
            ticketNumber = ticket.getTicketNumber();
        }
        if (aiAllowed && (requiresHuman || isExplicitHumanRequestText(customerMessage))
                && conversationOwnershipService != null) {
            conversationOwnershipService.requestHumanHandoff(
                    convId,
                    "Caller requested human agent during voice call",
                    rollingSummary,
                    "GENERAL",
                    "HIGH",
                    null);
        }

        // Automatically compute the full executive AI summary (and follow-up ticket if
        // unresolved)
        // right after the closing turn commits, so the Conversations UI shows it
        // immediately.
        if ("CALL_CLOSING".equalsIgnoreCase(detectedIntent)) {
            schedulePostCallSummary(org.getTenantSchema(), convId);
        }

        String ownershipState = conversationOwnershipService != null
                ? conversationOwnershipService.getOrInitializeOwnership(convId).getOwnershipState()
                : (Boolean.TRUE.equals(conversation.getAiHandled()) ? "AI_ACTIVE" : "HUMAN_REQUESTED");

        return Map.of(
                "conversationId", convId.toString(),
                "ticketNumber", ticketNumber != null ? ticketNumber : "",
                "ownershipState", ownershipState);
    }

    /**
     * Ensures every completed voice conversation (with >= 1 customer utterance) has a finalized duration
     * and a linked support ticket (TKT-xxxxx), then triggers async post-call AI summarization.
     */
    @Transactional
    public Map<String, Object> finalizeVoiceCall(OrganizationEntity org, FinalizeVoiceCallRequestDto req) {
        ConversationEntity conversation = resolveVoiceConversation(req);
        if (conversation == null) {
            return Map.of("conversationId", "", "ticketNumber", "", "ticketCreated", false);
        }

        UUID convId = conversation.getId();
        conversation.setEndedAt(Instant.now());
        if (req.getConnectedSeconds() != null && req.getConnectedSeconds() > 0) {
            conversation.setDurationSeconds(req.getConnectedSeconds().intValue());
        }

        List<ConversationMessageEntity> msgs = conversationMessageRepository.findByConversationIdOrderByCreatedAtAsc(convId);
        ConversationMessageEntity firstCustomerMsg = msgs.stream()
                .filter(m -> "CUSTOMER".equalsIgnoreCase(m.getSenderType()) && m.getContent() != null && !m.getContent().isBlank())
                .findFirst()
                .orElse(null);

        if (firstCustomerMsg == null) {
            conversationRepository.save(conversation);
            return Map.of("conversationId", convId.toString(), "ticketNumber", "", "ticketCreated", false);
        }

        var existingTicketOpt = ticketRepository.findFirstByConversationIdOrderByCreatedAtDesc(convId);
        TicketEntity ticket;
        boolean ticketCreated = false;
        if (existingTicketOpt.isPresent()) {
            ticket = existingTicketOpt.get();
        } else {
            String topic = (conversation.getSummary() != null && !conversation.getSummary().isBlank())
                    ? conversation.getSummary()
                    : firstCustomerMsg.getContent();
            String priority = ("NEGATIVE".equalsIgnoreCase(conversation.getSentiment())
                    || Boolean.FALSE.equals(conversation.getAiHandled())) ? "HIGH" : "MEDIUM";
            ticket = createSupportTicket(
                    conversation.getCustomerId(),
                    convId,
                    priority,
                    "NEW",
                    "Post-Call Support Ticket: " + truncate(topic, 110));
            ticketCreated = true;
        }

        conversationRepository.save(conversation);
        if (conversationOwnershipService != null) {
            conversationOwnershipService.markCompleted(convId);
        }
        schedulePostCallSummary(org.getTenantSchema(), convId);

        String trackingToken = ticketAccessTokenService != null
                ? ticketAccessTokenService.issueTrackingLinkToken(ticket.getId(), conversation.getCustomerId())
                : "";

        return Map.of(
                "conversationId", convId.toString(),
                "ticketId", ticket.getId().toString(),
                "ticketNumber", ticket.getTicketNumber(),
                "trackingToken", trackingToken,
                "ticketCreated", ticketCreated);
    }

    private ConversationEntity resolveVoiceConversation(FinalizeVoiceCallRequestDto req) {
        if (req == null) return null;
        if (req.getConversationId() != null && !req.getConversationId().isBlank()
                && !"null".equalsIgnoreCase(req.getConversationId())) {
            try {
                var byId = conversationRepository.findById(UUID.fromString(req.getConversationId().trim()));
                if (byId.isPresent()) return byId.get();
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (req.getSenderHandle() != null && !req.getSenderHandle().isBlank()) {
            String handle = req.getSenderHandle().trim().toLowerCase();
            return customerIdentityRepository
                    .findByChannelTypeAndExternalHandle(ChannelType.WEB_VOICE_CHAT.name(), handle)
                    .flatMap(id -> conversationRepository.findFirstByCustomerIdAndChannelTypeOrderByCreatedAtDesc(
                            id.getCustomerId(), ChannelType.WEB_VOICE_CHAT.name()))
                    .orElse(null);
        }
        return null;
    }

    private void schedulePostCallSummary(String tenantSchema, UUID convId) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    conversationWorkspaceService.triggerAsyncPostCallSummary(tenantSchema, convId);
                }
            });
        } else {
            conversationWorkspaceService.triggerAsyncPostCallSummary(tenantSchema, convId);
        }
    }

    @Transactional
    public Map<String, Object> requestStepUpOtp(OrganizationEntity org, OtpRequestDto req) {
        ChannelType channelType = ChannelType.valueOf(req.getChannelType().trim().toUpperCase());
        String handle = req.getSenderHandle().trim().toLowerCase();

        resolveOrCreateCustomer(NormalizedInboundMessage.builder()
                .tenantKey(org.getTenantKey())
                .channelType(channelType)
                .senderHandle(handle)
                .senderName("Customer")
                .normalizedText("")
                .preAuthenticatedSession(false)
                .build());

        CustomerIdentityEntity identity = customerIdentityRepository
                .findByChannelTypeAndExternalHandle(channelType.name(), handle)
                .orElseThrow();

        String otpCode = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        Instant expiresAt = Instant.now().plus(5, ChronoUnit.MINUTES);
        identity.setOtpHash(sha256Hex(otpCode));
        identity.setOtpExpiresAt(expiresAt);
        customerIdentityRepository.save(identity);
        otpFailedAttempts.remove(otpAttemptKey(org.getTenantKey(), channelType.name(), handle));

        String emailDeliveryStatus = "NOT_APPLICABLE";
        if (handle.contains("@") && outboundDispatcher != null) {
            String subject = "[" + org.getName() + "] Your Verification Code";
            String body = "Your 6-digit verification code is: " + otpCode + "\n\nThis code expires in 5 minutes.";
            emailDeliveryStatus = outboundDispatcher.sendEmail(handle, subject, body).deliveryStatus();
        }

        log.info("Issued step-up OTP for tenant={}, channel={}, handle={}, emailStatus={}",
                org.getTenantKey(), channelType, handle, emailDeliveryStatus);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("otpSent", true);
        response.put("expiresAtUtc", expiresAt.toString());
        response.put("emailDeliveryStatus", emailDeliveryStatus);
        if (otpSandboxPreviewEnabled) {
            response.put("sandboxPreviewOtp", otpCode);
        }
        return response;
    }

    @Transactional
    public Map<String, Object> confirmStepUpOtp(OrganizationEntity org, OtpConfirmDto req) {
        String channelType = req.getChannelType().trim().toUpperCase();
        String handle = req.getSenderHandle().trim().toLowerCase();
        String attemptKey = otpAttemptKey(org.getTenantKey(), channelType, handle);

        CustomerIdentityEntity identity = customerIdentityRepository
                .findByChannelTypeAndExternalHandle(channelType, handle)
                .orElseThrow(() -> new ApiException("No active verification challenge found for this handle.",
                        HttpStatus.NOT_FOUND));

        if (identity.getOtpHash() == null || identity.getOtpExpiresAt() == null
                || identity.getOtpExpiresAt().isBefore(Instant.now())) {
            throw new ApiException("OTP has expired. Please request a new code.", HttpStatus.BAD_REQUEST);
        }

        String providedHash = sha256Hex(req.getOtpCode().trim());
        if (!MessageDigest.isEqual(identity.getOtpHash().getBytes(StandardCharsets.UTF_8),
                providedHash.getBytes(StandardCharsets.UTF_8))) {
            int failures = otpFailedAttempts.computeIfAbsent(attemptKey, k -> new AtomicInteger(0)).incrementAndGet();
            if (failures >= MAX_OTP_FAILED_ATTEMPTS) {
                identity.setOtpHash(null);
                identity.setOtpExpiresAt(null);
                customerIdentityRepository.save(identity);
                otpFailedAttempts.remove(attemptKey);
                throw new ApiException("Too many invalid OTP attempts. Please request a new verification code.",
                        HttpStatus.TOO_MANY_REQUESTS);
            }
            throw new ApiException("Invalid OTP code.", HttpStatus.UNAUTHORIZED);
        }

        otpFailedAttempts.remove(attemptKey);
        identity.setVerificationLevel("OTP_VERIFIED");
        identity.setOtpHash(null);
        identity.setOtpExpiresAt(null);
        identity.setVerifiedAt(Instant.now());
        customerIdentityRepository.save(identity);

        customerRepository.findById(identity.getCustomerId()).ifPresent(c -> {
            c.setVerificationStatus("OTP_VERIFIED");
            customerRepository.save(c);
        });

        return Map.of("verified", true, "verificationLevel", "OTP_VERIFIED", "customerId", identity.getCustomerId());
    }

    private String otpAttemptKey(String tenantKey, String channelType, String handle) {
        return tenantKey + ":" + channelType + ":" + handle;
    }

    private ResolvedCustomer resolveOrCreateCustomer(NormalizedInboundMessage msg) {
        if (unifiedCustomerIdentityService != null) {
            var unified = unifiedCustomerIdentityService.resolveOrLinkCustomer(msg);
            return new ResolvedCustomer(unified.customerId(), unified.verificationLevel());
        }
        String handle = msg.getSenderHandle().trim().toLowerCase();
        var existingOpt = customerIdentityRepository.findByChannelTypeAndExternalHandle(msg.getChannelType().name(),
                handle);

        if (existingOpt.isPresent()) {
            CustomerIdentityEntity idEntity = existingOpt.get();
            if (msg.isPreAuthenticatedSession() && "UNVERIFIED".equals(idEntity.getVerificationLevel())) {
                idEntity.setVerificationLevel("SESSION_VERIFIED");
                idEntity.setVerifiedAt(Instant.now());
                customerIdentityRepository.save(idEntity);
            }
            return new ResolvedCustomer(idEntity.getCustomerId(), idEntity.getVerificationLevel());
        }

        String initialVerification = msg.isPreAuthenticatedSession()
                ? "SESSION_VERIFIED"
                : (msg.getChannelType() == ChannelType.EMAIL ? "EMAIL_VERIFIED" : "UNVERIFIED");

        String phone = (msg.getChannelType() == ChannelType.TELEPHONE_CALL
                || msg.getChannelType() == ChannelType.WHATSAPP) ? handle : null;
        String email = handle.contains("@") ? handle : null;

        CustomerEntity customer = customerRepository.save(CustomerEntity.builder()
                .id(UUID.randomUUID())
                .internalCode("CUS-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase())
                .fullName(msg.getSenderName())
                .primaryPhone(phone)
                .primaryEmail(email)
                .verificationStatus(initialVerification)
                .build());

        customerIdentityRepository.save(CustomerIdentityEntity.builder()
                .id(UUID.randomUUID())
                .customerId(customer.getId())
                .channelType(msg.getChannelType().name())
                .externalHandle(handle)
                .verificationLevel(initialVerification)
                .build());

        return new ResolvedCustomer(customer.getId(), initialVerification);
    }

    private void recordToolCall(
            UUID conversationId, UUID ticketId, String toolName, String riskLevel,
            String status, String sanitizedInput, String verifiedOutput, int latencyMs) {
        conversationToolCallRepository.save(ConversationToolCallEntity.builder()
                .id(UUID.randomUUID())
                .conversationId(conversationId)
                .ticketId(ticketId)
                .toolName(toolName)
                .riskLevel(riskLevel)
                .status(status)
                .sanitizedInput(sanitizedInput)
                .verifiedOutput(verifiedOutput)
                .latencyMs(latencyMs)
                .build());
    }

    private TicketEntity createSupportTicket(
            UUID customerId, UUID conversationId, String priority, String status, String subject) {
        String normalizedStatus = "NEW".equalsIgnoreCase(status) ? "OPEN" : status;
        TicketEntity created;
        if (ticketManagementService != null) {
            String channel = conversationId != null
                    ? conversationRepository.findById(conversationId).map(ConversationEntity::getChannelType).orElse("WEB_TEXT_CHAT")
                    : "WEB_TEXT_CHAT";
            created = ticketManagementService.createInteractionTicket(
                    customerId, conversationId, channel, priority, normalizedStatus, subject, null);
        } else {
            UUID deptId = departmentRepository.findFirstByOrderByIsDefaultDescCreatedAtAsc()
                    .map(DepartmentEntity::getId)
                    .orElseThrow(
                            () -> new ApiException("No support department configured.", HttpStatus.INTERNAL_SERVER_ERROR));

            created = ticketRepository.save(TicketEntity.builder()
                    .id(UUID.randomUUID())
                    .ticketNumber("TKT-" + (10000 + SECURE_RANDOM.nextInt(89999)))
                    .customerId(customerId)
                    .conversationId(conversationId)
                    .departmentId(deptId)
                    .priority(priority)
                    .status(normalizedStatus)
                    .subject(subject)
                    .build());
        }
        if (agentRoutingEngineService != null && created.getAssignedAgentId() == null
                && ("OPEN".equalsIgnoreCase(created.getStatus()) || "NEW".equalsIgnoreCase(created.getStatus()))) {
            try {
                agentRoutingEngineService.assignTicket(
                        created.getId(),
                        new com.supportplatform.core.modules.workspace.dto.Phase2AgentAndTakeoverDtos.RouteTicketRequest(
                                "AUTO", null, null, "Auto-routed on interaction escalation"),
                        null);
            } catch (Exception ex) {
                log.debug("Auto-routing skipped/queued for ticket {}: {}", created.getTicketNumber(), ex.getMessage());
            }
        }
        return created;
    }

    private boolean isExplicitHumanRequestText(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String lower = text.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("human agent")
                || lower.contains("speak to a human")
                || lower.contains("speak with a human")
                || lower.contains("talk to a human")
                || lower.contains("real person")
                || lower.contains("live agent")
                || lower.contains("transfer to agent")
                || lower.contains("customer care")
                || lower.contains("మానవ")
                || lower.contains("మనిషితో మాట్లాడ")
                || lower.contains("ఏజెంట్");
    }

    private String truncate(String s, int max) {
        if (s == null)
            return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private String sha256Hex(String input) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 failed", e);
        }
    }

    private record ResolvedCustomer(UUID customerId, String verificationLevel) {
    }
}
