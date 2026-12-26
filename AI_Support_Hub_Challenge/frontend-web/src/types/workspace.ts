export interface TenantRbacCatalogDto {
  activeStaffCount: number;
  maxAgentSeats: number;
  roles: {
    roleCode: string;
    displayName: string;
    description: string;
    defaultFunctionalities: string[];
  }[];
  functionalities: {
    code: string;
    moduleName: string;
    displayName: string;
    description: string;
  }[];
}

export interface TenantUserSummaryDto {
  id: string;
  fullName: string;
  email: string;
  phone: string | null;
  roleCode: string;
  status: 'ACTIVE' | 'SUSPENDED';
  effectiveFunctionalityCount: number;
  customOverrideCount: number;
  departmentNames: string[];
  lastLoginAtUtc: string | null;
  createdAtUtc: string | null;
}

export interface TenantUserDetailDto {
  id: string;
  fullName: string;
  email: string;
  phone: string | null;
  roleCode: string;
  status: 'ACTIVE' | 'SUSPENDED';
  departmentIds: string[];
  roleDefaultFunctionalities: string[];
  grantedFunctionalities: string[];
  revokedFunctionalities: string[];
  effectiveFunctionalities: string[];
  lastLoginAtUtc: string | null;
  createdAtUtc: string | null;
}

export interface DepartmentDto {
  id: string;
  code: string;
  name: string;
  description: string | null;
  isDefault: boolean;
  teamCount: number;
  createdAtUtc: string | null;
}

export interface SupportTeamDto {
  id: string;
  departmentId: string;
  departmentName: string;
  name: string;
  routingStrategy: 'ROUND_ROBIN' | 'LEAST_LOADED' | 'SKILL_MATCH' | string;
  createdAtUtc: string | null;
}

export interface SlaPolicyDto {
  id: string;
  priority: string;
  firstResponseMinutes: number;
  resolutionMinutes: number;
  pauseOnWaitingCustomer: boolean;
}

export interface ChannelConfigDto {
  channelType: 'WEB_TEXT_CHAT' | 'WEB_VOICE_CHAT' | 'TELEPHONE_CALL' | 'WHATSAPP' | 'EMAIL' | string;
  displayName: string;
  isEnabled: boolean;
  providerName: string;
  endpointAddress: string | null;
  externalAccountId?: string | null;
  welcomeMessage: string;
  hasEncryptedCredentials?: boolean;
  credentialsHint?: string | null;
  allowedDomains?: string | null;
  lastTestedAtUtc?: string | null;
  lastTestStatus?: string | null;
  lastTestMessage?: string | null;
  updatedAtUtc: string | null;
}

export interface ChannelTestResultDto {
  channelType: string;
  status: string;
  message: string;
  testedAtUtc: string;
}

export interface RetentionPolicyDto {
  ticketRetentionDays: number;
  auditLogRetentionDays: number;
  attachmentRetentionDays: number;
  piiMaskingEnabled: boolean;
  updatedAtUtc?: string | null;
}

export interface TenantAgentSummaryDto {
  userId: string;
  organizationId: string;
  employeeCode: string | null;
  fullName: string;
  email: string;
  phone: string | null;
  roleCode: string;
  status: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED' | 'PENDING_INVITE' | string;
  teamId: string | null;
  teamName: string | null;
  availabilityStatus: string;
  online: boolean;
  activeTicketCount: number;
  maxConcurrentTickets: number;
  activeConversationCount: number;
  maxConcurrentConversations: number;
  supportedLanguages: string;
  lastLoginAtUtc: string | null;
  createdAtUtc: string | null;
}

export interface TenantAgentDetailDto {
  userId: string;
  organizationId: string;
  employeeCode: string | null;
  fullName: string;
  email: string;
  phone: string | null;
  roleCode: string;
  status: string;
  teamId: string | null;
  teamName: string | null;
  teamIds: string[];
  departmentIds: string[];
  availabilityStatus: string;
  online: boolean;
  activeTicketCount: number;
  maxConcurrentTickets: number;
  activeConversationCount: number;
  maxConcurrentConversations: number;
  shiftStartTime: string;
  shiftEndTime: string;
  workingDays: string;
  supportedLanguages: string;
  skills: string[];
  usedAgentSeats: number;
  maxAgentSeats: number;
  availableAgentSeats: number;
  invitationStatus: string | null;
  invitationToken?: string | null;
  invitationUrl?: string | null;
  deactivatedAtUtc: string | null;
  lastLoginAtUtc: string | null;
  createdAtUtc: string | null;
}

export interface SeatQuotaSummaryDto {
  activeAgents: number;
  pendingInvitations: number;
  usedSeats: number;
  maxAgentSeats: number;
  availableSeats: number;
  planCode: string;
}

export interface TeamMemberSummaryDto {
  agentId: string;
  employeeCode: string | null;
  fullName: string;
  email: string;
  roleCode: string;
  availabilityStatus: string;
  online: boolean;
  isLead: boolean;
  activeTicketCount: number;
  maxConcurrentTickets: number;
  joinedAtUtc: string | null;
}

export interface TenantTeamDetailDto {
  id: string;
  organizationId: string;
  departmentId: string;
  departmentName: string;
  name: string;
  description: string | null;
  routingStrategy: string;
  categoryCodes: string | null;
  supervisorId: string | null;
  supervisorName: string | null;
  memberCount: number;
  availableMemberCount: number;
  openQueueTickets: number;
  members: TeamMemberSummaryDto[];
  createdAtUtc: string | null;
}

export interface TenantQueueSnapshotDto {
  teams: TenantTeamDetailDto[];
  totalOpenTickets: number;
  unassignedCount: number;
  unassignedTickets: {
    id: string;
    ticketNumber: string;
    subject: string;
    priority: string;
    categoryCode: string;
    supportTeamId: string | null;
    status: string;
    queuedAtUtc: string | null;
    createdAtUtc: string | null;
  }[];
}

export interface AuditLogSummaryDto {
  id: string;
  actorId: string;
  actorRole: string;
  actionType: string;
  targetResource: string;
  outcome: string;
  traceId: string | null;
  details: string | null;
  createdAtUtc: string | null;
}

export interface TicketSummaryDto {
  id: string;
  ticketNumber: string;
  subject: string;
  status: string;
  priority: string;
  channelType: string;
  customerName: string;
  customerHandle: string;
  departmentName: string;
  categoryCode: string;
  categoryName: string;
  sourceChannel: string;
  assignedAgentId: string | null;
  assignedAgentName: string | null;
  version: number;
  agentUnreadCustomerReply?: boolean;
  customerUnreadUpdates?: number;
  csatRating?: number | null;
  slaDueAtUtc?: string | null;
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
  assignedAtUtc: string | null;
  resolvedAtUtc: string | null;
  closedAtUtc: string | null;
}

export interface TicketCategoryDto {
  id: string;
  code: string;
  name: string;
  description: string | null;
  defaultPriority: string;
}

export interface AssignableAgentDto {
  id: string;
  fullName: string;
  email: string;
  roleCode: string;
  activeTicketCount: number;
}

export interface TicketActivityDto {
  id: string;
  activityType: string;
  actorName: string;
  actorRole: string;
  description: string;
  createdAtUtc: string | null;
}

export interface TicketStatusHistoryDto {
  id: string;
  fromStatus: string | null;
  toStatus: string;
  changedByName: string;
  reason: string | null;
  createdAtUtc: string | null;
}

export interface TicketAttachmentDto {
  id: string;
  ticketId: string;
  fileName: string;
  contentType: string;
  mediaKind: 'IMAGE' | 'DOCUMENT' | 'AUDIO' | 'SCREENSHOT' | 'OTHER' | string;
  fileSizeBytes: number;
  uploadedByName: string;
  createdAtUtc: string | null;
}

export interface LinkedTicketItemDto {
  linkId: string;
  ticketId: string;
  ticketNumber: string;
  subject: string;
  status: string;
  priority: string;
  linkType: string;
  direction: string;
  notes: string | null;
  createdAtUtc: string | null;
}

export interface LinkedConversationItemDto {
  conversationId: string;
  channelType: string;
  status: string;
  summary: string | null;
  linkReason: string;
  createdAtUtc: string | null;
}

export interface DuplicateTicketCandidateDto {
  ticketId: string;
  ticketNumber: string;
  subject: string;
  status: string;
  priority: string;
  similarityScore: number;
  createdAtUtc: string | null;
}

export interface TicketDetailDto {
  id: string;
  ticketNumber: string;
  subject: string;
  status: string;
  priority: string;
  channelType: string;
  sourceChannel: string;
  categoryId: string | null;
  categoryCode: string;
  categoryName: string;
  parentTicketId: string | null;
  customerId: string;
  customerName: string;
  customerEmail: string | null;
  customerPhone: string | null;
  customerVerificationStatus: string;
  departmentId: string;
  departmentName: string;
  assignedAgentId: string | null;
  assignedAgentName: string | null;
  resolutionSummary: string | null;
  conversationSummary: string | null;
  version: number;
  agentUnreadCustomerReply?: boolean;
  customerUnreadUpdates?: number;
  csatRating?: number | null;
  csatFeedback?: string | null;
  slaDueAtUtc?: string | null;
  callbacks?: CallbackRequestItem[];
  notifications?: OutboundNotificationItem[];
  comments: {
    id: string;
    authorName: string;
    authorRole: string;
    body: string;
    isInternal: boolean;
    channelType: string;
    createdAtUtc: string | null;
  }[];
  conversationMessages: {
    id: string;
    senderType: string;
    senderName: string;
    channelType: string;
    content: string;
    createdAtUtc: string | null;
  }[];
  activities: TicketActivityDto[];
  statusHistory: TicketStatusHistoryDto[];
  attachments: TicketAttachmentDto[];
  linkedTickets: LinkedTicketItemDto[];
  linkedConversations: LinkedConversationItemDto[];
  duplicateCandidates: DuplicateTicketCandidateDto[];
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
  assignedAtUtc: string | null;
  firstRespondedAtUtc: string | null;
  resolvedAtUtc: string | null;
  closedAtUtc: string | null;
}

export interface ApprovalRequestDto {
  id: string;
  ticketId: string | null;
  conversationId: string | null;
  customerName: string;
  toolName: string;
  riskLevel: string;
  actionSummary: string;
  sanitizedPayload: string | null;
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED' | string;
  decidedByName: string | null;
  decisionReason: string | null;
  version: number;
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
}

export interface AiAgentSummaryDto {
  id: string;
  name: string;
  personaTone: string;
  defaultLanguage: string;
  activeVersionNumber: number;
  isActive: boolean;
  activeConfig: AiConfigVersionDto | null;
  versions: AiConfigVersionDto[];
}

export interface AiConfigVersionDto {
  id: string;
  versionNumber: number;
  modelProvider: string;
  modelName: string;
  confidenceThreshold: number;
  maxClarificationTurns: number;
  systemInstructions: string;
  createdAtUtc: string | null;
}

export interface KnowledgeDocumentDto {
  id: string;
  title: string;
  sourceType: string;
  visibilityScope: 'PUBLIC_CUSTOMER' | 'INTERNAL_AGENT_ONLY' | string;
  status: 'PUBLISHED' | 'ARCHIVED' | string;
  activeVersion: number;
  chunkCount: number;
  originalFilename?: string | null;
  createdAtUtc: string | null;
  updatedAtUtc?: string | null;
}

export interface KnowledgeDocumentVersionDto {
  id: string;
  documentId: string;
  versionNumber: number;
  title: string;
  sourceType: string;
  originalFilename?: string | null;
  contentHash: string;
  chunkCount: number;
  createdByName?: string | null;
  createdAtUtc: string | null;
}

export interface KnowledgeChunkDto {
  id: string;
  chunkIndex: number;
  visibilityScope: string;
  sectionHeading?: string | null;
  content: string;
  tokenCount: number;
}

export interface OrganizationToolDto {
  id: string;
  toolName: string;
  category: string;
  riskLevel: 'LOW' | 'MEDIUM' | 'HIGH' | string;
  requiresConfirmation: boolean;
  isEnabled: boolean;
  createdAtUtc: string | null;
}

export interface IntegrationSummaryDto {
  id: string;
  name: string;
  integrationType: string;
  authStrategy: string;
  transportMode: string;
  sdkKeyId: string;
  healthStatus: string;
  mappingCount: number;
  updatedAtUtc: string | null;
}

export interface ConnectorSummaryDto {
  id: string;
  integrationId: string;
  connectorName: string;
  transportProtocol: string;
  status: string;
  secretReference: string;
  lastHeartbeatAtUtc: string | null;
}

export interface PublicOrganizationChannelsDto {
  tenantKey: string;
  organizationName: string;
  industryType: string;
  enabledChannels: {
    channelType: string;
    displayName: string;
    providerName: string;
    endpointAddress: string | null;
    welcomeMessage: string;
  }[];
}

export interface OmnichannelReplyResponseDto {
  conversationId: string;
  customerId: string;
  ticketId: string | null;
  ticketNumber: string | null;
  trackingToken?: string | null;
  approvalRequestId: string | null;
  channelType: string;
  conversationState: string;
  ownershipState?: string;
  activeAgentName?: string | null;
  estimatedWaitMinutes?: number | null;
  verificationLevel: string;
  replyText: string;
  voiceTtsPrompt: string | null;
  channelPayload: Record<string, unknown>;
  timestampUtc: string;
}

export interface LinkedTicketBadgeDto {
  ticketId: string;
  ticketNumber: string;
  status: string;
  priority: string;
  subject: string;
}

export interface ConversationSummaryDto {
  id: string;
  customerId: string;
  customerName: string;
  channelType: string;
  status: string;
  aiHandled: boolean;
  ownershipState?: string;
  assignedAgentId?: string | null;
  summary: string | null;
  detectedIntent: string | null;
  sentiment: string;
  resolutionType: 'OPEN' | 'RESOLVED_BY_AI' | 'ACTION_COMPLETED' | 'ESCALATED_TO_HUMAN' | string;
  durationSeconds: number;
  creditsBilled: number;
  messageCount: number;
  toolCallCount: number;
  linkedTicket: LinkedTicketBadgeDto | null;
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
}

export interface RagSourceItemDto {
  documentId?: string;
  title: string;
  sourceType: string;
  versionNumber?: number;
  sectionHeading?: string;
  score?: number;
}

export interface ConversationMessageDto {
  id: string;
  senderType: string;
  senderName: string | null;
  channelType: string;
  content: string;
  sources?: RagSourceItemDto[] | null;
  confidenceScore?: number | null;
  createdAtUtc: string | null;
}

export interface ConversationToolCallDto {
  id: string;
  ticketId: string | null;
  toolName: string;
  riskLevel: string;
  status: string;
  sanitizedInput: string | null;
  verifiedOutput: string | null;
  latencyMs: number;
  createdAtUtc: string | null;
}

export interface ConversationDetailDto {
  conversation: ConversationSummaryDto;
  messages: ConversationMessageDto[];
  toolCalls: ConversationToolCallDto[];
}

export interface AgentSkillItem {
  skillCode: string;
  proficiencyLevel: number;
  primarySkill: boolean;
}

export interface AgentRosterItem {
  userId: string;
  fullName: string;
  email: string;
  roleCode: string;
  availabilityStatus: 'AVAILABLE' | 'BUSY' | 'AWAY' | 'OFFLINE' | string;
  statusReason: string | null;
  online: boolean;
  lastHeartbeatAt: string | null;
  lastAssignedAt: string | null;
  roundRobinSeq: number;
  activeTicketCount: number;
  maxConcurrentTickets: number;
  activeConversationCount: number;
  maxConcurrentConversations: number;
  shiftStartTime: string;
  shiftEndTime: string;
  timezoneId: string;
  workingDays: string;
  withinShift: boolean;
  routingWeight: number;
  autoAcceptEnabled: boolean;
  eligibleForAutoRoute: boolean;
  skills: AgentSkillItem[];
}

export interface TicketAssignmentResult {
  ticketId: string;
  ticketNumber: string;
  assignedAgentId: string | null;
  assignedAgentName: string | null;
  assignedTeamId: string | null;
  assignmentMethod: string;
  routingScore: number;
  routingReason: string;
  queueWaitSeconds: number;
  queuedWaitingForAgent: boolean;
  status: string;
  assignedAt: string | null;
}

export interface TicketAssignmentHistoryItem {
  id: string;
  ticketId: string;
  assignedAgentId: string | null;
  assignedAgentName: string | null;
  assignedTeamId: string | null;
  assignedByUserId: string | null;
  assignmentMethod: string;
  routingScore: number | null;
  routingReason: string | null;
  queueWaitSeconds: number;
  active: boolean;
  assignedAt: string;
  unassignedAt: string | null;
}

export interface ConversationOwnershipInfo {
  conversationId: string;
  ownershipState: 'AI_ACTIVE' | 'HUMAN_REQUESTED' | 'HUMAN_ACTIVE' | 'COMPLETED' | string;
  activeAgentId: string | null;
  activeAgentName: string | null;
  previousAgentId: string | null;
  escalationReason: string | null;
  aiSummary: string | null;
  queuedAt: string | null;
  takenOverAt: string | null;
  releasedAt: string | null;
  completedAt: string | null;
  queueWaitSeconds: number;
  stateSequence: number;
  version: number;
  estimatedWaitMinutes: number;
}

export interface TakeoverQueueItem {
  conversationId: string;
  customerId: string | null;
  customerName: string;
  customerHandle: string | null;
  channelType: string;
  ownershipState: string;
  activeAgentId: string | null;
  activeAgentName: string | null;
  escalationReason: string | null;
  aiSummary: string | null;
  queuedAt: string | null;
  waitSeconds: number;
  stateSequence: number;
  version: number;
  linkedTicketNumber: string | null;
  linkedTicketPriority: string | null;
  latestMessagePreview: string | null;
}

export interface AgentTransferHistoryItem {
  id: string;
  conversationId: string;
  ticketId: string | null;
  fromOwnerType: string;
  fromAgentId: string | null;
  fromAgentName: string | null;
  toOwnerType: string;
  toAgentId: string | null;
  toAgentName: string | null;
  transferType: string;
  reason: string | null;
  actorUserId: string | null;
  createdAt: string;
}

export interface PublicMessageItem {
  id: string;
  senderType: string;
  senderName: string | null;
  content: string;
  createdAt: string;
}

export interface PublicConversationPoll {
  conversationId: string;
  ownershipState: string;
  activeAgentId: string | null;
  activeAgentName: string | null;
  estimatedWaitMinutes: number;
  stateSequence: number;
  messages: PublicMessageItem[];
}

export interface OutboundNotificationItem {
  id: string;
  channelType: string;
  recipientHandle: string;
  subject: string | null;
  messagePreview: string;
  trackingUrl: string;
  deliveryStatus: string;
  createdAtUtc: string | null;
}

export interface CallbackRequestItem {
  id: string;
  callbackPhone: string;
  preferredWindow: string;
  notes: string | null;
  status: string;
  createdAtUtc: string | null;
}

export interface PublicTicketSummary {
  id: string;
  ticketNumber: string;
  subject: string;
  status: string;
  priority: string;
  categoryName: string;
  sourceChannel: string;
  assignedAgentName: string | null;
  resolutionSummary: string | null;
  slaDueAtUtc: string | null;
  unreadUpdates: number;
  csatRating: number | null;
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
}

export interface PublicTicketMessage {
  id: string;
  source: string;
  senderType: string;
  senderName: string | null;
  content: string;
  createdAtUtc: string | null;
}

export interface CommunicationPreferencesItem {
  emailOptIn: boolean;
  whatsappOptIn: boolean;
  smsOptIn: boolean;
  voiceCallbackOptIn: boolean;
  preferredChannel: string;
  preferredLanguage: string;
  quietHoursStart: string | null;
  quietHoursEnd: string | null;
  consentSource?: string;
  consentRecordedAtUtc?: string | null;
}

export interface CrossChannelInteractionItem {
  conversationId: string;
  channelType: string;
  status: string;
  ownershipState: string | null;
  summary: string | null;
  messageCount: number;
  updatedAtUtc: string | null;
}

export interface TicketTrackSessionResponse {
  trackingToken: string;
  expiresAtUtc: string;
  ticket: PublicTicketDetail;
}

export interface PublicTicketDetail {
  id: string;
  ticketNumber: string;
  subject: string;
  status: string;
  priority: string;
  categoryName: string;
  sourceChannel: string;
  customerName: string;
  customerHandle: string;
  departmentName?: string;
  assignedAgentName: string | null;
  conversationSummary: string | null;
  resolutionSummary: string | null;
  slaDueAtUtc: string | null;
  slaResolutionMinutes: number;
  csatRating: number | null;
  csatFeedback: string | null;
  timeline: PublicTicketMessage[];
  statusHistory?: TicketStatusHistoryDto[];
  attachments: TicketAttachmentDto[];
  callbacks: CallbackRequestItem[];
  notifications: OutboundNotificationItem[];
  preferences?: CommunicationPreferencesItem | null;
  crossChannelHistory?: CrossChannelInteractionItem[];
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
  resolvedAtUtc: string | null;
  closedAtUtc: string | null;
}
