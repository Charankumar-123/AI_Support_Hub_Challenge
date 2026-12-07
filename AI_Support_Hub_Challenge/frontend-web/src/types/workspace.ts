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
  welcomeMessage: string;
  updatedAtUtc: string | null;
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
  assignedAgentId: string | null;
  assignedAgentName: string | null;
  version: number;
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
}

export interface TicketDetailDto {
  id: string;
  ticketNumber: string;
  subject: string;
  status: string;
  priority: string;
  channelType: string;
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
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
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
  createdAtUtc: string | null;
}

export interface KnowledgeChunkDto {
  id: string;
  chunkIndex: number;
  visibilityScope: string;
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
  approvalRequestId: string | null;
  channelType: string;
  conversationState: string;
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

export interface ConversationMessageDto {
  id: string;
  senderType: string;
  senderName: string | null;
  channelType: string;
  content: string;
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
