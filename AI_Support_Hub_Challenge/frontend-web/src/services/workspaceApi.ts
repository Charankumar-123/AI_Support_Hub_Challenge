import { ENV } from '../config/env';
import { apiRequest } from './apiClient';
import type { PagedResponse } from '../types/api';
import type {
  AgentRosterItem,
  AgentSkillItem,
  AgentTransferHistoryItem,
  AiAgentSummaryDto,
  ApprovalRequestDto,
  AssignableAgentDto,
  AuditLogSummaryDto,
  ChannelConfigDto,
  ChannelTestResultDto,
  CommunicationPreferencesItem,
  ConnectorSummaryDto,
  ConversationDetailDto,
  ConversationOwnershipInfo,
  ConversationSummaryDto,
  DepartmentDto,
  IntegrationSummaryDto,
  KnowledgeChunkDto,
  KnowledgeDocumentDto,
  KnowledgeDocumentVersionDto,
  OmnichannelReplyResponseDto,
  OrganizationToolDto,
  PublicConversationPoll,
  PublicMessageItem,
  PublicOrganizationChannelsDto,
  PublicTicketDetail,
  PublicTicketSummary,
  RetentionPolicyDto,
  SeatQuotaSummaryDto,
  SlaPolicyDto,
  SupportTeamDto,
  TakeoverQueueItem,
  TenantAgentDetailDto,
  TenantAgentSummaryDto,
  TenantQueueSnapshotDto,
  TenantRbacCatalogDto,
  TenantTeamDetailDto,
  TenantUserDetailDto,
  TenantUserSummaryDto,
  TicketAssignmentHistoryItem,
  TicketAssignmentResult,
  TicketAttachmentDto,
  TicketCategoryDto,
  TicketDetailDto,
  TicketSummaryDto,
  TicketTrackSessionResponse,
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
      externalAccountId?: string;
      welcomeMessage: string;
      apiCredential?: string;
      allowedDomains?: string;
    }
  ) =>
    apiRequest<ChannelConfigDto>(`/workspace/channels/${encodeURIComponent(channelType)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  testChannel: (channelType: string) =>
    apiRequest<ChannelTestResultDto>(`/workspace/channels/${encodeURIComponent(channelType)}/test`, {
      method: 'POST',
    }),
  rotateChannelSecret: (channelType: string, apiCredential: string) =>
    apiRequest<ChannelConfigDto>(`/workspace/channels/${encodeURIComponent(channelType)}/rotate-secret`, {
      method: 'POST',
      body: JSON.stringify({ apiCredential }),
    }),
  getRetentionPolicy: () => apiRequest<RetentionPolicyDto>('/workspace/config/retention-policy'),
  updateRetentionPolicy: (body: RetentionPolicyDto) =>
    apiRequest<RetentionPolicyDto>('/workspace/config/retention-policy', {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  listAuditLogs: (page = 0, size = 30) =>
    apiRequest<PagedResponse<AuditLogSummaryDto>>(`/workspace/audit-logs?page=${page}&size=${size}`),
  exportAuditLogs: () => apiRequest<AuditLogSummaryDto[]>('/workspace/audit-logs/export', {}, {}, true, true),
};

export const tenantAgentApi = {
  getQuota: () => apiRequest<SeatQuotaSummaryDto>('/tenant/agents/quota', {}, {}, true, true),
  listAgents: (params: { role?: string; status?: string; teamId?: string; search?: string; page?: number; size?: number } = {}) => {
    const query = new URLSearchParams();
    if (params.role && params.role !== 'ALL') query.set('role', params.role);
    if (params.status && params.status !== 'ALL') query.set('status', params.status);
    if (params.teamId) query.set('teamId', params.teamId);
    if (params.search?.trim()) query.set('search', params.search.trim());
    query.set('page', String(params.page ?? 0));
    query.set('size', String(params.size ?? 50));
    return apiRequest<PagedResponse<TenantAgentSummaryDto>>(`/tenant/agents?${query.toString()}`, {}, {}, true, true);
  },
  inviteAgent: (body: {
    fullName: string;
    email: string;
    phone?: string;
    roleCode: string;
    employeeCode?: string;
    teamId?: string;
    supportedLanguages?: string;
    maxConcurrentTickets?: number;
    maxConcurrentConversations?: number;
  }) =>
    apiRequest<TenantAgentDetailDto>('/tenant/agents/invite', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  getAgentDetail: (id: string) => apiRequest<TenantAgentDetailDto>(`/tenant/agents/${id}`, {}, {}, true, true),
  updateAgent: (
    id: string,
    body: {
      fullName?: string;
      phone?: string;
      employeeCode?: string;
      roleCode?: string;
      teamId?: string;
      supportedLanguages?: string;
      maxConcurrentTickets?: number;
      maxConcurrentConversations?: number;
    }
  ) =>
    apiRequest<TenantAgentDetailDto>(`/tenant/agents/${id}`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    }),
  updateStatus: (id: string, status: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED', reason?: string) =>
    apiRequest<TenantAgentDetailDto>(`/tenant/agents/${id}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status, reason }),
    }),
  softDeactivate: (id: string) =>
    apiRequest<TenantAgentDetailDto>(`/tenant/agents/${id}`, { method: 'DELETE' }),
  resendInvite: (id: string) =>
    apiRequest<TenantAgentDetailDto>(`/tenant/agents/${id}/resend-invite`, { method: 'POST' }),
};

export const tenantTeamApi = {
  listTeams: () => apiRequest<TenantTeamDetailDto[]>('/tenant/teams', {}, {}, true, true),
  createTeam: (body: {
    departmentId: string;
    name: string;
    routingStrategy: string;
    supervisorId?: string;
    description?: string;
    categoryCodes?: string;
  }) =>
    apiRequest<TenantTeamDetailDto>('/tenant/teams', {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateTeam: (
    teamId: string,
    body: {
      departmentId: string;
      name: string;
      routingStrategy: string;
      supervisorId?: string;
      description?: string;
      categoryCodes?: string;
    }
  ) =>
    apiRequest<TenantTeamDetailDto>(`/tenant/teams/${teamId}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  addMember: (teamId: string, agentId: string, isLead = false) =>
    apiRequest<TenantTeamDetailDto>(`/tenant/teams/${teamId}/members`, {
      method: 'POST',
      body: JSON.stringify({ agentId, isLead }),
    }),
  removeMember: (teamId: string, agentId: string) =>
    apiRequest<TenantTeamDetailDto>(`/tenant/teams/${teamId}/members/${agentId}`, {
      method: 'DELETE',
    }),
  getQueues: () => apiRequest<TenantQueueSnapshotDto>('/tenant/queues', {}, {}, true, true),
  assignTicket: (ticketId: string, body: { method?: string; targetAgentId?: string; targetTeamId?: string; reason?: string }) =>
    apiRequest<TicketAssignmentResult>(`/tenant/tickets/${ticketId}/assign`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  claimTicket: (ticketId: string) =>
    apiRequest<TicketAssignmentResult>(`/tenant/tickets/${ticketId}/claim`, { method: 'POST' }),
  reassignTicket: (ticketId: string, body: { method?: string; targetAgentId?: string; targetTeamId?: string; reason?: string }) =>
    apiRequest<TicketAssignmentResult>(`/tenant/tickets/${ticketId}/reassign`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
};

export const ticketWorkspaceApi = {
  listTickets: (
    queue = 'ALL',
    status = 'ALL',
    page = 0,
    size = 25,
    bypassCache = false,
    priority = 'ALL',
    category = 'ALL',
    search = ''
  ) =>
    apiRequest<PagedResponse<TicketSummaryDto>>(
      `/workspace/tickets?queue=${encodeURIComponent(queue)}&status=${encodeURIComponent(status)}&priority=${encodeURIComponent(priority)}&category=${encodeURIComponent(category)}&search=${encodeURIComponent(search)}&page=${page}&size=${size}`,
      {},
      {},
      true,
      bypassCache
    ),
  listCategories: () => apiRequest<TicketCategoryDto[]>('/workspace/tickets/categories'),
  listAssignableAgents: () => apiRequest<AssignableAgentDto[]>('/workspace/tickets/assignable-agents'),
  getDetail: (ticketId: string) => apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}`, {}, {}, true, true),
  createTicket: (body: {
    customerName: string;
    customerEmail?: string;
    customerPhone?: string;
    subject: string;
    priority: string;
    categoryCode?: string;
    channelType: string;
    assignedAgentId?: string;
    conversationId?: string;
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
  assignTicket: (
    ticketId: string,
    body: { agentId: string; expectedVersion?: number; reason?: string }
  ) =>
    apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}/assign`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  updateTicket: (
    ticketId: string,
    body: {
      status?: string;
      priority?: string;
      categoryCode?: string;
      assignedAgentId?: string;
      resolutionSummary?: string;
      statusReason?: string;
      expectedVersion?: number;
    }
  ) =>
    apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    }),
  addComment: (
    ticketId: string,
    body: { body: string; isInternal: boolean; requestCustomerInfo?: boolean }
  ) =>
    apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}/comments`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  linkTicket: (
    ticketId: string,
    body: { targetTicketId?: string; targetTicketNumber?: string; linkType: string; notes?: string }
  ) =>
    apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}/links`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  linkConversation: (ticketId: string, body: { conversationId: string; linkReason?: string }) =>
    apiRequest<TicketDetailDto>(`/workspace/tickets/${ticketId}/conversations`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  uploadAttachment: (
    ticketId: string,
    body: { fileName: string; contentType: string; dataBase64: string }
  ) =>
    apiRequest<TicketAttachmentDto>(`/workspace/tickets/${ticketId}/attachments`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  downloadAttachment: async (ticketId: string, attachmentId: string, fileName: string) => {
    const res = await fetch(
      `${ENV.API_BASE_URL}/workspace/tickets/${encodeURIComponent(ticketId)}/attachments/${encodeURIComponent(attachmentId)}/download`,
      { credentials: 'include' }
    );
    if (!res.ok) throw new Error(`Attachment download failed (HTTP ${res.status})`);
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = fileName;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  },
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
  listDocuments: () => apiRequest<KnowledgeDocumentDto[]>('/knowledge/documents', {}, {}, true, true),
  listChunks: (docId: string) => apiRequest<KnowledgeChunkDto[]>(`/knowledge/documents/${docId}/chunks`, {}, {}, true, true),
  listVersions: (docId: string) =>
    apiRequest<KnowledgeDocumentVersionDto[]>(`/knowledge/documents/${docId}/versions`, {}, {}, true, true),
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
  uploadDocument: (file: File, title?: string, sourceType = 'POLICY_DOC', visibilityScope = 'PUBLIC_CUSTOMER') => {
    const formData = new FormData();
    formData.append('file', file);
    if (title?.trim()) formData.append('title', title.trim());
    formData.append('sourceType', sourceType);
    formData.append('visibilityScope', visibilityScope);
    return apiRequest<KnowledgeDocumentDto>('/knowledge/documents/upload', {
      method: 'POST',
      body: formData,
    });
  },
  publishVersion: (
    docId: string,
    body: { title: string; sourceType: string; visibilityScope: string; content: string }
  ) =>
    apiRequest<KnowledgeDocumentDto>(`/knowledge/documents/${docId}/versions`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  uploadNewVersion: (docId: string, file: File, title?: string, sourceType?: string, visibilityScope?: string) => {
    const formData = new FormData();
    formData.append('file', file);
    if (title?.trim()) formData.append('title', title.trim());
    if (sourceType) formData.append('sourceType', sourceType);
    if (visibilityScope) formData.append('visibilityScope', visibilityScope);
    return apiRequest<KnowledgeDocumentDto>(`/knowledge/documents/${docId}/upload-version`, {
      method: 'POST',
      body: formData,
    });
  },
  rollbackVersion: (docId: string, versionNumber: number) =>
    apiRequest<KnowledgeDocumentDto>(`/knowledge/documents/${docId}/rollback/${versionNumber}`, {
      method: 'POST',
    }),
  reindexAll: () =>
    apiRequest<{ tenantSchema: string; rechunkedDocuments: number; indexedChunks: number }>('/knowledge/reindex', {
      method: 'POST',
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
  pollConversationMessages: (tenantKey: string, conversationId: string, handle: string) =>
    apiRequest<PublicConversationPoll>(
      `/public/channels/${encodeURIComponent(tenantKey)}/conversations/${encodeURIComponent(conversationId)}/messages?handle=${encodeURIComponent(handle)}`,
      {},
      {},
      true,
      true
    ),
  requestHuman: (tenantKey: string, conversationId: string, handle: string, reason?: string) =>
    apiRequest<ConversationOwnershipInfo>(
      `/public/channels/${encodeURIComponent(tenantKey)}/conversations/${encodeURIComponent(conversationId)}/request-human?handle=${encodeURIComponent(handle)}`,
      { method: 'POST', body: JSON.stringify({ reason: reason || 'Customer requested human agent' }) }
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

export const agentRoutingApi = {
  listRoster: () => apiRequest<AgentRosterItem[]>('/workspace/agents', {}, {}, true, true),
  getMyState: () => apiRequest<AgentRosterItem>('/workspace/agents/me', {}, {}, true, true),
  updateMyAvailability: (status: string, reason?: string) =>
    apiRequest<AgentRosterItem>('/workspace/agents/me/availability', {
      method: 'PUT',
      body: JSON.stringify({ status, reason }),
    }),
  sendHeartbeat: (online = true, activeSessionId?: string) =>
    apiRequest<AgentRosterItem>('/workspace/agents/me/heartbeat', {
      method: 'POST',
      body: JSON.stringify({ online, activeSessionId }),
    }),
  updateAgentProfile: (
    userId: string,
    body: {
      maxConcurrentTickets?: number;
      maxConcurrentConversations?: number;
      shiftStartTime?: string;
      shiftEndTime?: string;
      timezoneId?: string;
      workingDays?: string;
      routingWeight?: number;
      autoAcceptEnabled?: boolean;
      skills?: AgentSkillItem[];
    }
  ) =>
    apiRequest<AgentRosterItem>(`/workspace/agents/${userId}/profile`, {
      method: 'PUT',
      body: JSON.stringify(body),
    }),
  routeTicket: (
    ticketId: string,
    body: { method: string; targetAgentId?: string; targetTeamId?: string; reason?: string }
  ) =>
    apiRequest<TicketAssignmentResult>(`/workspace/routing/tickets/${ticketId}/assign`, {
      method: 'POST',
      body: JSON.stringify(body),
    }),
  claimTicketAtomic: (ticketId: string) =>
    apiRequest<TicketAssignmentResult>(`/workspace/routing/tickets/${ticketId}/claim`, {
      method: 'POST',
    }),
  listTicketAssignments: (ticketId: string) =>
    apiRequest<TicketAssignmentHistoryItem[]>(`/workspace/routing/tickets/${ticketId}/assignments`, {}, {}, true, true),
};

export const conversationTakeoverApi = {
  listQueue: (state = 'ALL', page = 0, size = 25) =>
    apiRequest<PagedResponse<TakeoverQueueItem>>(
      `/workspace/takeovers/queue?state=${encodeURIComponent(state)}&page=${page}&size=${size}`,
      {},
      {},
      true,
      true
    ),
  getOwnership: (conversationId: string) =>
    apiRequest<ConversationOwnershipInfo>(`/workspace/takeovers/${conversationId}/ownership`, {}, {}, true, true),
  requestHuman: (conversationId: string, reason?: string, aiSummary?: string) =>
    apiRequest<ConversationOwnershipInfo>(`/workspace/takeovers/${conversationId}/request-human`, {
      method: 'POST',
      body: JSON.stringify({ reason, aiSummary }),
    }),
  acceptTakeover: (conversationId: string, reason?: string) =>
    apiRequest<ConversationOwnershipInfo>(`/workspace/takeovers/${conversationId}/accept`, {
      method: 'POST',
      body: JSON.stringify({ reason }),
    }),
  sendReply: (conversationId: string, content: string, speakVoice = true) =>
    apiRequest<PublicMessageItem>(`/workspace/takeovers/${conversationId}/reply`, {
      method: 'POST',
      body: JSON.stringify({ content, speakVoice }),
    }),
  transfer: (conversationId: string, targetAgentId: string, reason?: string) =>
    apiRequest<ConversationOwnershipInfo>(`/workspace/takeovers/${conversationId}/transfer`, {
      method: 'POST',
      body: JSON.stringify({ targetAgentId, reason }),
    }),
  releaseToAi: (conversationId: string, reason?: string) =>
    apiRequest<ConversationOwnershipInfo>(`/workspace/takeovers/${conversationId}/release`, {
      method: 'POST',
      body: JSON.stringify({ reason }),
    }),
  complete: (conversationId: string, reason?: string) =>
    apiRequest<ConversationOwnershipInfo>(`/workspace/takeovers/${conversationId}/complete`, {
      method: 'POST',
      body: JSON.stringify({ reason }),
    }),
  listTransfers: (conversationId: string) =>
    apiRequest<AgentTransferHistoryItem[]>(`/workspace/takeovers/${conversationId}/transfers`, {}, {}, true, true),
};

export const customerTicketPortalApi = {
  requestTrackOtp: (tenantKey: string, ticketNumber: string, contactHandle: string) =>
    apiRequest<{ otpSent: boolean; ticketNumber: string; expiresAtUtc: string; sandboxPreviewOtp?: string }>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets/track/request-otp`,
      { method: 'POST', body: JSON.stringify({ ticketNumber, contactHandle }) }
    ),
  verifyTrackOtp: (tenantKey: string, ticketNumber: string, contactHandle: string, otpCode: string) =>
    apiRequest<TicketTrackSessionResponse>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets/track/verify-otp`,
      { method: 'POST', body: JSON.stringify({ ticketNumber, contactHandle, otpCode }) }
    ),
  listMyTickets: (tenantKey: string, trackToken: string, page = 0, size = 20) =>
    apiRequest<PagedResponse<PublicTicketSummary>>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets?track=${encodeURIComponent(trackToken)}&page=${page}&size=${size}`,
      {},
      {},
      true,
      true
    ),
  getMyTicket: (tenantKey: string, ticketNumber: string, trackToken: string) =>
    apiRequest<PublicTicketDetail>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets/${encodeURIComponent(ticketNumber)}?track=${encodeURIComponent(trackToken)}`,
      {},
      {},
      true,
      true
    ),
  replyToTicket: (tenantKey: string, ticketNumber: string, trackToken: string, message: string) =>
    apiRequest<PublicTicketDetail>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets/${encodeURIComponent(ticketNumber)}/reply?track=${encodeURIComponent(trackToken)}`,
      { method: 'POST', body: JSON.stringify({ message }) }
    ),
  uploadAttachment: (
    tenantKey: string,
    ticketNumber: string,
    trackToken: string,
    body: { fileName: string; contentType: string; dataBase64: string }
  ) =>
    apiRequest<TicketAttachmentDto>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets/${encodeURIComponent(ticketNumber)}/attachments?track=${encodeURIComponent(trackToken)}`,
      { method: 'POST', body: JSON.stringify(body) }
    ),
  attachmentDownloadUrl: (tenantKey: string, ticketNumber: string, attachmentId: string, trackToken: string) =>
    `${ENV.API_BASE_URL}/public/channels/${encodeURIComponent(tenantKey)}/tickets/${encodeURIComponent(ticketNumber)}/attachments/${encodeURIComponent(attachmentId)}/download?track=${encodeURIComponent(trackToken)}`,
  requestCallback: (
    tenantKey: string,
    ticketNumber: string,
    trackToken: string,
    body: { callbackPhone?: string; preferredWindow: string; notes?: string }
  ) =>
    apiRequest<PublicTicketDetail>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets/${encodeURIComponent(ticketNumber)}/callback?track=${encodeURIComponent(trackToken)}`,
      { method: 'POST', body: JSON.stringify(body) }
    ),
  submitResolutionFeedback: (
    tenantKey: string,
    ticketNumber: string,
    trackToken: string,
    body: { confirmedResolved: boolean; csatRating?: number; feedback?: string }
  ) =>
    apiRequest<PublicTicketDetail>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets/${encodeURIComponent(ticketNumber)}/resolution-feedback?track=${encodeURIComponent(trackToken)}`,
      { method: 'POST', body: JSON.stringify(body) }
    ),
  updatePreferences: (
    tenantKey: string,
    ticketNumber: string,
    trackToken: string,
    body: Partial<CommunicationPreferencesItem>
  ) =>
    apiRequest<CommunicationPreferencesItem>(
      `/public/channels/${encodeURIComponent(tenantKey)}/tickets/${encodeURIComponent(ticketNumber)}/preferences?track=${encodeURIComponent(trackToken)}`,
      { method: 'PUT', body: JSON.stringify(body) }
    ),
};
