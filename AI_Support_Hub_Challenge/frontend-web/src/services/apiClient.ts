import { ENV } from '../config/env';
import { clearAuthSession, setAuthSession } from '../store/authSession';
import type {
  APIResponse,
  AcceptInviteRequestDto,
  AdminCreditPackDto,
  AdminPlanDto,
  AdminRateCardDto,
  AuthSessionResponseDto,
  CreateCheckoutSessionRequestDto,
  CreateOnboardingRegistrationRequestDto,
  CreatePaymentOrderRequestDto,
  CreatePlatformUserRequestDto,
  InvitationPreviewDto,
  OnboardingProvisioningStatusResponseDto,
  OnboardingRegistrationDetailResponseDto,
  OnboardingRegistrationSummaryDto,
  OrganizationDetailDto,
  OrganizationLifecycleStatus,
  OrganizationSummaryDto,
  OrganizationUsageSummaryDto,
  PagedResponse,
  PaymentTransactionSummaryDto,
  PlatformOverviewDto,
  PlatformRbacCatalogResponseDto,
  PlatformUserDetailDto,
  PlatformUserSummaryDto,
  PricingCatalogResponseDto,
  RazorpayOrderResponseDto,
  RegisterOrganizationRequestDto,
  SagaSummaryDto,
  TenantKeyAvailabilityResponseDto,
  TenantSummaryDto,
  UpdateOrganizationSubscriptionRequestDto,
  UpdatePlatformUserAccessRequestDto,
  WorkspaceOverviewResponseDto,
} from '../types/api';

function generateTraceId(): string {
  return Array.from({ length: 32 }, () => Math.floor(Math.random() * 16).toString(16)).join('');
}

let inFlightRefreshPromise: Promise<boolean> | null = null;

// Single-flight in-flight GET deduplication & short-TTL cache
// Prevents React 18 StrictMode double-mounts and rapid route transitions from firing duplicate API calls
const inFlightGetRequests = new Map<string, Promise<APIResponse<unknown>>>();
const getResponseCache = new Map<string, { expiresAt: number; payload: APIResponse<unknown> }>();

const DEFAULT_GET_DEDUP_TTL_MS = 1000;
const MASTER_CATALOG_TTL_MS = 30_000;

function getCacheTtlForPath(path: string): number {
  if (path === '/public/onboarding/catalog' || path === '/platform/iam/rbac-catalog') {
    return MASTER_CATALOG_TTL_MS;
  }
  return DEFAULT_GET_DEDUP_TTL_MS;
}

export function invalidateApiCache(pathPrefix?: string): void {
  if (!pathPrefix) {
    getResponseCache.clear();
    return;
  }
  for (const key of Array.from(getResponseCache.keys())) {
    if (key.startsWith(pathPrefix)) {
      getResponseCache.delete(key);
    }
  }
}

async function attemptSilentRefresh(): Promise<boolean> {
  if (inFlightRefreshPromise) {
    return inFlightRefreshPromise;
  }
  inFlightRefreshPromise = (async () => {
    try {
      const res = await fetch(`${ENV.API_BASE_URL}/auth/refresh`, {
        method: 'POST',
        credentials: 'include',
        headers: {
          'Content-Type': 'application/json',
          'X-Trace-Id': generateTraceId(),
        },
      });
      if (!res.ok) {
        clearAuthSession();
        return false;
      }
      const text = await res.text();
      if (!text.trim()) {
        clearAuthSession();
        return false;
      }
      const payload = JSON.parse(text) as APIResponse<AuthSessionResponseDto>;
      if (payload.status === 'SUCCESS' && payload.data) {
        setAuthSession(payload.data);
        return true;
      }
      clearAuthSession();
      return false;
    } catch {
      clearAuthSession();
      return false;
    } finally {
      inFlightRefreshPromise = null;
    }
  })();

  return inFlightRefreshPromise;
}

async function executeFetch<T>(
  path: string,
  options: RequestInit = {},
  customHeaders: Record<string, string> = {},
  allowRefreshRetry = true
): Promise<APIResponse<T>> {
  const headers: Record<string, string> = {
    'X-Trace-Id': generateTraceId(),
    ...customHeaders,
  };
  if (!(options.body instanceof FormData) && !('Content-Type' in headers)) {
    headers['Content-Type'] = 'application/json';
  }

  const response = await fetch(`${ENV.API_BASE_URL}${path}`, {
    ...options,
    credentials: 'include',
    headers,
  });

  if (
    response.status === 401 &&
    allowRefreshRetry &&
    !path.startsWith('/auth/login') &&
    !path.startsWith('/auth/platform/login') &&
    !path.startsWith('/auth/refresh') &&
    !path.startsWith('/public/')
  ) {
    const refreshed = await attemptSilentRefresh();
    if (refreshed) {
      return executeFetch<T>(path, options, customHeaders, false);
    }
  }

  const rawText = await response.text();
  if (!rawText || !rawText.trim()) {
    throw new Error(`Service unavailable (HTTP ${response.status}). Ensure API Gateway & Core Service are running.`);
  }

  let payload: APIResponse<T>;
  try {
    payload = JSON.parse(rawText) as APIResponse<T>;
  } catch {
    throw new Error(`Unexpected non-JSON response from server (HTTP ${response.status}).`);
  }

  if (!response.ok || payload.status === 'ERROR') {
    throw new Error(payload.message || `Request failed with HTTP ${response.status}`);
  }
  return payload;
}

/**
 * Zero-Trust Cookie HTTP Client:
 * - Always sends `credentials: 'include'` so HttpOnly cookies flow through API Gateway.
 * - Never reads or writes tokens to localStorage/sessionStorage.
 * - Deduplicates concurrent identical GET requests (single-flight) + short TTL cache so
 *   React 18 StrictMode double-mounts and rapid re-renders never double-hit the backend.
 * - Automatically invalidates GET cache after any mutating request (POST/PUT/PATCH/DELETE).
 * - Automatically performs single-flight silent refresh on HTTP 401 and retries once.
 */
export async function apiRequest<T>(
  path: string,
  options: RequestInit = {},
  customHeaders: Record<string, string> = {},
  allowRefreshRetry = true,
  bypassCache = false
): Promise<APIResponse<T>> {
  return request<T>(path, options, customHeaders, allowRefreshRetry, bypassCache);
}

async function request<T>(
  path: string,
  options: RequestInit = {},
  customHeaders: Record<string, string> = {},
  allowRefreshRetry = true,
  bypassCache = false
): Promise<APIResponse<T>> {
  const method = (options.method || 'GET').toUpperCase();

  if (method !== 'GET') {
    const result = await executeFetch<T>(path, options, customHeaders, allowRefreshRetry);
    // Invalidate cached GET responses so UI immediately reflects mutations
    invalidateApiCache();
    return result;
  }

  if (!bypassCache) {
    const cached = getResponseCache.get(path);
    if (cached && cached.expiresAt > Date.now()) {
      return cached.payload as APIResponse<T>;
    }
    const inFlight = inFlightGetRequests.get(path);
    if (inFlight) {
      return inFlight as Promise<APIResponse<T>>;
    }
  }

  const promise = executeFetch<T>(path, options, customHeaders, allowRefreshRetry)
    .then((payload) => {
      getResponseCache.set(path, {
        expiresAt: Date.now() + getCacheTtlForPath(path),
        payload: payload as APIResponse<unknown>,
      });
      return payload;
    })
    .finally(() => {
      inFlightGetRequests.delete(path);
    });

  inFlightGetRequests.set(path, promise as Promise<APIResponse<unknown>>);
  return promise;
}

export const onboardingApi = {
  getPricingCatalog: async (): Promise<APIResponse<PricingCatalogResponseDto>> => {
    return request<PricingCatalogResponseDto>('/public/onboarding/catalog');
  },

  checkTenantKey: async (
    tenantKey: string
  ): Promise<APIResponse<TenantKeyAvailabilityResponseDto>> => {
    return request<TenantKeyAvailabilityResponseDto>(
      `/public/onboarding/check-tenant-key?tenantKey=${encodeURIComponent(tenantKey)}`
    );
  },

  /**
   * Streamlined single-shot pre-checkout:
   * Validates org + admin + plan, creates Razorpay order, sets HttpOnly edesk_onboarding_claim cookie.
   */
  createCheckoutSession: async (
    body: CreateCheckoutSessionRequestDto,
    idempotencyKey: string
  ): Promise<APIResponse<RazorpayOrderResponseDto>> => {
    return request<RazorpayOrderResponseDto>(
      '/public/onboarding/checkout-session',
      {
        method: 'POST',
        body: JSON.stringify(body),
      },
      { 'X-Idempotency-Key': idempotencyKey }
    );
  },

  createRegistration: async (
    body: CreateOnboardingRegistrationRequestDto
  ): Promise<APIResponse<OnboardingRegistrationDetailResponseDto>> => {
    return request<OnboardingRegistrationDetailResponseDto>('/public/onboarding/registrations', {
      method: 'POST',
      body: JSON.stringify(body),
    });
  },

  createPaymentOrder: async (
    registrationId: string,
    body: CreatePaymentOrderRequestDto,
    idempotencyKey: string
  ): Promise<APIResponse<RazorpayOrderResponseDto>> => {
    return request<RazorpayOrderResponseDto>(
      `/public/onboarding/registrations/${registrationId}/payment-order`,
      {
        method: 'POST',
        body: JSON.stringify(body),
      },
      { 'X-Idempotency-Key': idempotencyKey }
    );
  },

  simulateWebhookCaptureInDevMode: async (
    registrationId: string
  ): Promise<APIResponse<OnboardingProvisioningStatusResponseDto>> => {
    return request<OnboardingProvisioningStatusResponseDto>(
      `/public/webhooks/razorpay/simulate-capture/${registrationId}`,
      { method: 'POST' }
    );
  },

  getProvisioningStatus: async (
    registrationId: string
  ): Promise<APIResponse<OnboardingProvisioningStatusResponseDto>> => {
    return request<OnboardingProvisioningStatusResponseDto>(
      `/public/onboarding/registrations/${registrationId}/status`,
      {},
      {},
      true,
      true
    );
  },

  retryProvisioning: async (
    registrationId: string
  ): Promise<APIResponse<OnboardingProvisioningStatusResponseDto>> => {
    return request<OnboardingProvisioningStatusResponseDto>(
      `/public/onboarding/registrations/${registrationId}/retry-provisioning`,
      { method: 'POST' }
    );
  },

  claimSession: async (
    registrationId: string,
    claimToken?: string
  ): Promise<APIResponse<AuthSessionResponseDto>> => {
    return request<AuthSessionResponseDto>(
      `/public/onboarding/registrations/${registrationId}/claim-session`,
      {
        method: 'POST',
        body: JSON.stringify(claimToken ? { claimToken } : {}),
      }
    );
  },
};

export const authApi = {
  login: async (
    tenantKey: string,
    email: string,
    password: string
  ): Promise<APIResponse<AuthSessionResponseDto>> => {
    return request<AuthSessionResponseDto>('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ tenantKey, email, password }),
    });
  },

  platformLogin: async (
    email: string,
    password: string
  ): Promise<APIResponse<AuthSessionResponseDto>> => {
    return request<AuthSessionResponseDto>('/auth/platform/login', {
      method: 'POST',
      body: JSON.stringify({ email, password }),
    });
  },

  previewInvite: async (token: string): Promise<APIResponse<InvitationPreviewDto>> => {
    return request<InvitationPreviewDto>(
      `/public/invitations/preview?token=${encodeURIComponent(token)}`,
      {},
      {},
      false,
      true
    );
  },

  acceptInvite: async (body: AcceptInviteRequestDto): Promise<APIResponse<AuthSessionResponseDto>> => {
    return request<AuthSessionResponseDto>(
      '/auth/accept-invite',
      {
        method: 'POST',
        body: JSON.stringify(body),
      },
      {},
      false
    );
  },

  me: async (): Promise<APIResponse<AuthSessionResponseDto>> => {
    return request<AuthSessionResponseDto>('/auth/me');
  },

  logout: async (): Promise<void> => {
    try {
      await request<{ signedOut: boolean }>('/auth/logout', { method: 'POST' }, {}, false);
    } finally {
      clearAuthSession();
    }
  },
};

export const workspaceApi = {
  getOverview: async (): Promise<APIResponse<WorkspaceOverviewResponseDto>> => {
    return request<WorkspaceOverviewResponseDto>('/workspace/overview');
  },
};

export const platformIamApi = {
  getRbacCatalog: async (): Promise<APIResponse<PlatformRbacCatalogResponseDto>> => {
    return request<PlatformRbacCatalogResponseDto>('/platform/iam/rbac-catalog');
  },
  listUsers: async (page = 0, size = 20): Promise<APIResponse<PagedResponse<PlatformUserSummaryDto>>> => {
    return request<PagedResponse<PlatformUserSummaryDto>>(`/platform/iam/users?page=${page}&size=${size}`);
  },
  getUserDetail: async (userId: string): Promise<APIResponse<PlatformUserDetailDto>> => {
    return request<PlatformUserDetailDto>(`/platform/iam/users/${userId}`);
  },
  createUser: async (body: CreatePlatformUserRequestDto): Promise<APIResponse<PlatformUserDetailDto>> => {
    return request<PlatformUserDetailDto>('/platform/iam/users', {
      method: 'POST',
      body: JSON.stringify(body),
    });
  },
  updateUserAccess: async (
    userId: string,
    body: UpdatePlatformUserAccessRequestDto
  ): Promise<APIResponse<PlatformUserDetailDto>> => {
    return request<PlatformUserDetailDto>(`/platform/iam/users/${userId}/access`, {
      method: 'PUT',
      body: JSON.stringify(body),
    });
  },
};

export const platformBillingApi = {
  listPlans: async (): Promise<APIResponse<AdminPlanDto[]>> => {
    return request<AdminPlanDto[]>('/platform/billing/plans');
  },
  upsertPlan: async (body: Omit<AdminPlanDto, 'updatedAtUtc'>): Promise<APIResponse<AdminPlanDto>> => {
    return request<AdminPlanDto>('/platform/billing/plans', {
      method: 'PUT',
      body: JSON.stringify(body),
    });
  },
  listCreditPacks: async (): Promise<APIResponse<AdminCreditPackDto[]>> => {
    return request<AdminCreditPackDto[]>('/platform/billing/credit-packs');
  },
  upsertCreditPack: async (
    body: Omit<AdminCreditPackDto, 'updatedAtUtc'>
  ): Promise<APIResponse<AdminCreditPackDto>> => {
    return request<AdminCreditPackDto>('/platform/billing/credit-packs', {
      method: 'PUT',
      body: JSON.stringify(body),
    });
  },
  listRateCards: async (): Promise<APIResponse<AdminRateCardDto[]>> => {
    return request<AdminRateCardDto[]>('/platform/billing/rate-cards');
  },
  updateRateCard: async (
    usageCategory: string,
    body: {
      displayName: string;
      creditsPerUnit: number;
      unitLabel: string;
      chargePolicy: string;
      isActive: boolean;
    }
  ): Promise<APIResponse<AdminRateCardDto>> => {
    return request<AdminRateCardDto>(`/platform/billing/rate-cards/${encodeURIComponent(usageCategory)}`, {
      method: 'PUT',
      body: JSON.stringify(body),
    });
  },
  listTransactions: async (
    page = 0,
    size = 20
  ): Promise<APIResponse<PagedResponse<PaymentTransactionSummaryDto>>> => {
    return request<PagedResponse<PaymentTransactionSummaryDto>>(
      `/platform/billing/transactions?page=${page}&size=${size}`
    );
  },
};

export interface PlatformLlmProviderStatusDto {
  providerKey: string;
  displayName: string;
  defaultModel: string;
  configured: boolean;
  active: boolean;
}

export interface PlatformLlmSettingsDto {
  activeProvider: string;
  activeModel: string;
  updatedBy: string;
  updatedAtUtc: string;
  availableProviders: PlatformLlmProviderStatusDto[];
}

export interface PlatformVoiceProviderStatusDto {
  providerKey: string;
  displayName: string;
  description: string;
  sttReady: boolean;
  ttsReady: boolean;
  configured: boolean;
  active?: boolean;
  activeRole?: string | null;
}

export interface PlatformVoiceSettingsDto {
  routingMode: string;
  indicPrimary: string;
  updatedBy: string;
  updatedAtUtc: string;
  availableProviders: PlatformVoiceProviderStatusDto[];
}

export const platformVoiceApi = {
  getSpeechSettings: async (): Promise<APIResponse<PlatformVoiceSettingsDto>> => {
    return request<PlatformVoiceSettingsDto>('/platform/voice/speech-settings', {}, {}, true, true);
  },
  updateSpeechSettings: async (body: {
    routingMode: string;
    indicPrimary?: string;
  }): Promise<APIResponse<PlatformVoiceSettingsDto>> => {
    return request<PlatformVoiceSettingsDto>('/platform/voice/speech-settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    });
  },
};

export const platformAiApi = {
  getLlmSettings: async (): Promise<APIResponse<PlatformLlmSettingsDto>> => {
    return request<PlatformLlmSettingsDto>('/platform/ai/llm-settings', {}, {}, true, true);
  },
  updateLlmSettings: async (body: {
    activeProvider: string;
    activeModel?: string;
  }): Promise<APIResponse<PlatformLlmSettingsDto>> => {
    return request<PlatformLlmSettingsDto>('/platform/ai/llm-settings', {
      method: 'PUT',
      body: JSON.stringify(body),
    });
  },
};

export const platformOpsApi = {
  getHealthStreamUrl: (): string => `${ENV.API_BASE_URL}/platform/ops/health/stream`,
  getOverview: async (bypassCache = true): Promise<APIResponse<PlatformOverviewDto>> => {
    return request<PlatformOverviewDto>('/platform/ops/overview', {}, {}, true, bypassCache);
  },
  listTenants: async (page = 0, size = 20, bypassCache = false): Promise<APIResponse<PagedResponse<TenantSummaryDto>>> => {
    return request<PagedResponse<TenantSummaryDto>>(`/platform/ops/tenants?page=${page}&size=${size}`, {}, {}, true, bypassCache);
  },
  updateTenantStatus: async (
    organizationId: string,
    status: 'ACTIVE' | 'SUSPENDED'
  ): Promise<APIResponse<TenantSummaryDto>> => {
    return request<TenantSummaryDto>(`/platform/ops/tenants/${organizationId}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status }),
    });
  },
  listSagas: async (page = 0, size = 20, bypassCache = false): Promise<APIResponse<PagedResponse<SagaSummaryDto>>> => {
    return request<PagedResponse<SagaSummaryDto>>(`/platform/ops/sagas?page=${page}&size=${size}`, {}, {}, true, bypassCache);
  },
  retrySaga: async (registrationId: string): Promise<APIResponse<SagaSummaryDto>> => {
    return request<SagaSummaryDto>(`/platform/ops/sagas/${registrationId}/retry`, {
      method: 'POST',
    });
  },
  listOnboardingRegistrations: async (
    page = 0,
    size = 20
  ): Promise<APIResponse<PagedResponse<OnboardingRegistrationSummaryDto>>> => {
    return request<PagedResponse<OnboardingRegistrationSummaryDto>>(
      `/platform/ops/onboarding-registrations?page=${page}&size=${size}`
    );
  },
};

export const platformOrgApi = {
  registerOrganization: async (
    body: RegisterOrganizationRequestDto
  ): Promise<APIResponse<OrganizationDetailDto>> => {
    return request<OrganizationDetailDto>('/platform/organizations', {
      method: 'POST',
      body: JSON.stringify(body),
    });
  },
  listOrganizations: async (
    params: { status?: string; search?: string; page?: number; size?: number } = {},
    bypassCache = false
  ): Promise<APIResponse<PagedResponse<OrganizationSummaryDto>>> => {
    const query = new URLSearchParams();
    if (params.status && params.status !== 'ALL') query.set('status', params.status);
    if (params.search?.trim()) query.set('search', params.search.trim());
    query.set('page', String(params.page ?? 0));
    query.set('size', String(params.size ?? 20));
    return request<PagedResponse<OrganizationSummaryDto>>(
      `/platform/organizations?${query.toString()}`,
      {},
      {},
      true,
      bypassCache
    );
  },
  getOrganizationDetail: async (
    organizationId: string,
    bypassCache = true
  ): Promise<APIResponse<OrganizationDetailDto>> => {
    return request<OrganizationDetailDto>(
      `/platform/organizations/${organizationId}`,
      {},
      {},
      true,
      bypassCache
    );
  },
  getOrganizationUsage: async (
    organizationId: string,
    bypassCache = true
  ): Promise<APIResponse<OrganizationUsageSummaryDto>> => {
    return request<OrganizationUsageSummaryDto>(
      `/platform/organizations/${organizationId}/usage`,
      {},
      {},
      true,
      bypassCache
    );
  },
  updateStatus: async (
    organizationId: string,
    status: OrganizationLifecycleStatus | 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED',
    reason?: string
  ): Promise<APIResponse<OrganizationDetailDto>> => {
    return request<OrganizationDetailDto>(`/platform/organizations/${organizationId}/status`, {
      method: 'PATCH',
      body: JSON.stringify({ status, reason }),
    });
  },
  updateSubscription: async (
    organizationId: string,
    body: UpdateOrganizationSubscriptionRequestDto
  ): Promise<APIResponse<OrganizationDetailDto>> => {
    return request<OrganizationDetailDto>(`/platform/organizations/${organizationId}/subscription`, {
      method: 'PATCH',
      body: JSON.stringify(body),
    });
  },
  resendInvitation: async (
    organizationId: string
  ): Promise<APIResponse<OrganizationDetailDto>> => {
    return request<OrganizationDetailDto>(`/platform/organizations/${organizationId}/invitations/resend`, {
      method: 'POST',
    });
  },
};
