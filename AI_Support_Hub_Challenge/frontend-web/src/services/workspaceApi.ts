import { apiRequest } from './apiClient';
import type { PagedResponse } from '../types/api';
import type {
  AiAgentSummaryDto,
  ApprovalRequestDto,
  AuditLogSummaryDto,
  ChannelConfigDto,
  ConnectorSummaryDto,
  ConversationDetailDto,
  ConversationSummaryDto,
  DepartmentDto,
  IntegrationSummaryDto,
  KnowledgeChunkDto,
  KnowledgeDocumentDto,
  OmnichannelReplyResponseDto,
  OrganizationToolDto,
  PublicOrganizationChannelsDto,
  SlaPolicyDto,
  SupportTeamDto,
  TenantRbacCatalogDto,
  TenantUserDetailDto,
  TenantUserSummaryDto,
  TicketDetailDto,
  TicketSummaryDto,
} from '../types/workspace';

export const tenantIamApi = {
  getRbacCatalog: () => apiRequest<TenantRbacCatalogDto>('/workspace/iam/rbac-catalog'),
  listUsers: (page = 0, size = 30) =>
    apiRequest<PagedResponse<TenantUserSummaryDto>>(`/workspace/iam/users?page=${page}&size=${size}`),
  getUserDetail: (userId: string) =>
    apiRequest<TenantUserDetailDto>(`/workspace/iam/users/${userId}`),
  createUser: (body: {
    fullName: string;
    email: string;
    phone?: string;
    password: string;
    roleCode: string;
    departmentIds: string[];
    grantedFunctionalities: string[];
    revokedFunctionalities: string[];
  }) =>
    apiRequest<TenantUserDetailDto>('/workspace/iam/users', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateUserAccess: (
    userId: string,
    body: {
      roleCode: string;
      status: 'ACTIVE' | 'SUSPENDED';
      departmentIds: string[];
      grantedFunctionalities: string[];
      revokedFunctionalities: string[];
    }
  ) =>
    apiRequest<TenantUserDetailDto>(`/workspace/iam/users/${userId}/access`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
};

export const supportOrgConfigApi = {
  listDepartments: () => apiRequest<DepartmentDto[]>('/workspace/config/departments'),
  createDepartment: (body: { code: string; name: string; description?: string }) =>
    apiRequest<DepartmentDto>('/workspace/config/departments', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  listTeams: () => apiRequest<SupportTeamDto[]>('/workspace/config/teams'),
  createTeam: (body: { departmentId: string; name: string; routingStrategy: string }) =>
    apiRequest<SupportTeamDto>('/workspace/config/teams', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  listSlaPolicies: () => apiRequest<SlaPolicyDto[]>('/workspace/config/sla-policies'),
  updateSlaPolicy: (
    priority: string,
    body: { firstResponseMinutes: number; resolutionMinutes: number; pauseOnWaitingCustomer: boolean }
  ) =>
    apiRequest<SlaPolicyDto>(`/workspace/config/sla-policies/${encodeURIComponent(priority)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  listChannels: () => apiRequest<ChannelConfigDto[]>('/workspace/channels'),
  updateChannel: (
    channelType: string,
    body: {
      displayName: string;
      isEnabled: boolean;
      providerName: string;
      endpointAddress?: string;
      welcomeMessage: string;
    }
  ) =>
    apiRequest<ChannelConfigDto>(`/workspace/channels/${encodeURIComponent(channelType)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  listAuditLogs: (page = 0, size = 30) =>
    apiRequest<PagedResponse<AuditLogSummaryDto>>(`/workspace/audit-logs?page=${page}&size=${size}`),
};

export const ticketWorkspaceApi = {
  listTickets: (queue = 'ALL', status = 'ALL', page = 0, size = 25, bypassCache = false) =>
    apiRequest<PagedResponse<TicketSummaryDto>>(
      `/workspace/tickets?queue=${encodeURIComponent(queue)}&status=${encodeURIComponent(status)}&page=${page}&size=${size}`,
      {},
      {},
      true,
      bypassCache
    ),
  getDetail: (ticketId: string) => apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}`, {}, {}, true, true),
  createTicket: (body: {
    customerName: string;
    customerEmail?: string;
    customerPhone?: string;
    subject: string;
    priority: string;
    channelType: string;
    initialMessage?: string;
  }) =>
    apiRequest<TicketDetailDto>('/workspace/tickets', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  claimTicket: (ticketId: string, expectedVersion?: number) =>
    apiRequest<TicketDetailDto>(
      `/workspace/tickets/${ticketId}/claim${expectedVersion !== undefined ? `?expectedVersion=${expectedVersion}` : ''}`,
      { method: 'POST' }
    ),
  updateTicket: (
    ticketId: string,
    body: { status?: string; priority?: string; resolutionSummary?: string; expectedVersion?: number }
  ) =>
    apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    }),
  addComment: (ticketId: string, body: { body: string; isInternal: boolean }) =>
    apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}/comments`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
};

export const supervisorApprovalApi = {
  listApprovals: (status = 'ALL', page = 0, size = 25, bypassCache = false) =>
    apiRequest<PagedResponse<ApprovalRequestDto>>(
      `/workspace/approvals?status=${encodeURIComponent(status)}&page=${page}&size=${size}`,
      {},
      {},
      true,
      bypassCache
    ),
  decide: (
    approvalId: string,
    body: { decision: 'APPROVED' | 'REJECTED'; decisionReason: string; expectedVersion?: number }
  ) =>
    apiRequest<ApprovalRequestDto>(`/workspace/approvals/${approvalId}/decision`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
};

export const aiStudioApi = {
  listAgents: () => apiRequest<AiAgentSummaryDto[]>('/ai/agents'),
  publishVersion: (
    agentId: string,
    body: {
      agentName: string;
      personaTone: string;
      defaultLanguage: string;
      modelProvider: string;
      modelName: string;
      confidenceThreshold: number;
      maxClarificationTurns: number;
      systemInstructions: string;
    }
  ) =>
    apiRequest<AiAgentSummaryDto>(`/ai/agents/${agentId}/versions`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  rollbackVersion: (agentId: string, versionNumber: number) =>
    apiRequest<AiAgentSummaryDto>(`/ai/agents/${agentId}/rollback/${versionNumber}`, { method: 'POST' }),
  listTools: () => apiRequest<OrganizationToolDto[]>('/tools/catalog'),
  createTool: (body: { toolName: string; category: string; riskLevel: string; requiresConfirmation: boolean }) =>
    apiRequest<OrganizationToolDto>('/tools/catalog', { method: 'POST', body: JSON.stringify(body) }),
  updateToolPolicy: (
    toolId: string,
    body: { riskLevel: string; requiresConfirmation: boolean; isEnabled: boolean }
  ) =>
    apiRequest<OrganizationToolDto>(`/tools/catalog/${toolId}`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    }),
};

export const knowledgeBaseApi = {
  listDocuments: () => apiRequest<KnowledgeDocumentDto[]>('/knowledge/documents'),
  listChunks: (docId: string) => apiRequest<KnowledgeChunkDto[]>(`/knowledge/documents/${docId}/chunks`),
  createDocument: (body: {
    title: string;
    sourceType: string;
    visibilityScope: string;
    content: string;
  }) =>
    apiRequest<KnowledgeDocumentDto>('/knowledge/documents', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateStatus: (docId: string, status: 'PUBLISHED' | 'ARCHIVED') =>
    apiRequest<KnowledgeDocumentDto>(`/knowledge/documents/${docId}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status }),
    }),
};

export const integrationStudioApi = {
  listIntegrations: () => apiRequest<IntegrationSummaryDto[]>('/integrations'),
  createIntegration: (body: {
    name: string;
    integrationType: string;
    authStrategy: string;
    transportMode: string;
  }) =>
    apiRequest<IntegrationSummaryDto>('/integrations', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  rotateKey: (integrationId: string) =>
    apiRequest<IntegrationSummaryDto>(`/integrations/${integrationId}/rotate-key`, { method: 'POST' }),
  listConnectors: () => apiRequest<ConnectorSummaryDto[]>('/integrations/connectors'),
  registerConnector: (body: {
    integrationId?: string;
    connectorName: string;
    transportProtocol: string;
    secretReference: string;
  }) =>
    apiRequest<ConnectorSummaryDto>('/integrations/connectors', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
};

export const omnichannelApi = {
  getPublicConfig: (tenantKey: string) =>
    apiRequest<PublicOrganizationChannelsDto>(`/public/channels/${encodeURIComponent(tenantKey)}/config`),
  sendChannelMessage: (
    tenantKey: string,
    channelType: 'WEB_TEXT_CHAT' | 'WEB_VOICE_CHAT' | 'TELEPHONE_CALL' | 'WHATSAPP' | 'EMAIL',
    body: {
      conversationId?: string;
      senderHandle: string;
      senderName?: string;
      message: string;
      subject?: string;
      dtmfDigits?: string;
    }
  ) => {
    const endpointMap: Record<typeof channelType, string> = {
      WEB_TEXT_CHAT: 'web-chat/messages',
      WEB_VOICE_CHAT: 'web-voice/messages',
      TELEPHONE_CALL: 'telephone/webhook',
      WHATSAPP: 'whatsapp/webhook',
      EMAIL: 'email/inbound',
    };
    return apiRequest<OmnichannelReplyResponseDto>(
      `/public/channels/${encodeURIComponent(tenantKey)}/${endpointMap[channelType]}`,
      { method: 'POST', body: JSON.stringify(body) }
    );
  },
  requestOtp: (tenantKey: string, channelType: string, senderHandle: string) =>
    apiRequest<{ otpSent: boolean; expiresAtUtc: string; sandboxPreviewOtp?: string }>(
      `/public/channels/${encodeURIComponent(tenantKey)}/verify/request-otp`,
      { method: 'POST', body: JSON.stringify({ channelType, senderHandle }) }
    ),
  confirmOtp: (tenantKey: string, channelType: string, senderHandle: string, otpCode: string) =>
    apiRequest<{ verified: boolean; verificationLevel: string; customerId: string }>(
      `/public/channels/${encodeURIComponent(tenantKey)}/verify/confirm-otp`,
      { method: 'POST', body: JSON.stringify({ channelType, senderHandle, otpCode }) }
    ),
  endWebVoiceCall: (tenantKey: string, callSessionId: string, connectedSeconds: number) =>
    apiRequest<{ metered: boolean; connectedSeconds: number; creditsCharged?: number; balanceAfter?: number }>(
      `/voice/public/web/${encodeURIComponent(tenantKey)}/end-call`,
      { method: 'POST', body: JSON.stringify({ callSessionId, connectedSeconds }) }
    ),
};

export const conversationWorkspaceApi = {
  listConversations: (channelType = 'ALL', resolutionType = 'ALL', page = 0, size = 25, bypassCache = false) =>
    apiRequest<PagedResponse<ConversationSummaryDto>>(
      `/workspace/conversations?channelType=${encodeURIComponent(channelType)}&resolutionType=${encodeURIComponent(resolutionType)}&page=${page}&size=${size}`,
      {},
      {},
      true,
      bypassCache
    ),
  getDetail: (conversationId: string) =>
    apiRequest<ConversationDetailDto>(`/workspace/conversations/${conversationId}`, {}, {}, true, true),
  regenerateSummary: (conversationId: string) =>
    apiRequest<ConversationDetailDto>(`/workspace/conversations/${conversationId}/summarize`, { method: 'POST' }),
};
