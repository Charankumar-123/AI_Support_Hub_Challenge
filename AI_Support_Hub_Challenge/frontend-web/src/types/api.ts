export interface APIResponse<T> {
  status: 'SUCCESS' | 'ERROR';
  success: boolean;
  message: string;
  httpStatus: number;
  data: T;
  timestampUtc?: string;
  traceId?: string;
}

export interface PagedResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  last: boolean;
}

export interface PlanItemDto {
  planCode: string;
  displayName: string;
  tagline: string;
  monthlyPricePaise: number;
  annualPricePaise: number;
  monthlyPriceUsd: number;
  includedMonthlyCredits: number;
  maxAgentSeats: number;
  entitlements: string[];
  highlightBadge: string | null;
}

export interface CreditPackItemDto {
  packCode: string;
  displayName: string;
  credits: number;
  pricePaise: number;
  priceUsd: number;
  bonusPercentage: number;
}

export interface RateCardItemDto {
  usageCategory: string;
  displayName: string;
  creditsPerUnit: number;
  unitLabel: string;
  chargePolicy: string;
}

export interface PricingCatalogResponseDto {
  plans: PlanItemDto[];
  creditTopUpPacks: CreditPackItemDto[];
  rateCards: RateCardItemDto[];
}

export interface TenantKeyAvailabilityResponseDto {
  requestedKey: string;
  normalizedTenantKey: string;
  targetTenantSchema: string;
  available: boolean;
  message: string;
}

export interface CreateCheckoutSessionRequestDto {
  organizationName: string;
  tenantKey: string;
  industryType: string;
  defaultTimezone: string;
  defaultLanguage: string;
  adminFullName: string;
  adminEmail: string;
  adminPhone: string;
  adminPassword: string;
  planCode: string;
  billingCycle: 'MONTHLY' | 'ANNUAL';
  creditPackCode: string;
  autoRechargeEnabled: boolean;
  autoRechargeThreshold: number;
  autoRechargeAmount: number;
}

export interface CreateOnboardingRegistrationRequestDto {
  organizationName: string;
  tenantKey: string;
  industryType: string;
  defaultTimezone: string;
  defaultLanguage: string;
  adminFullName: string;
  adminEmail: string;
  adminPhone: string;
  adminPassword: string;
  planCode: string;
  billingCycle: 'MONTHLY' | 'ANNUAL';
  creditPackCode: string;
}

export interface OnboardingRegistrationDetailResponseDto {
  registrationId: string;
  organizationName: string;
  tenantKey: string;
  tenantSchema: string;
  industryType: string;
  adminFullName: string;
  adminEmail: string;
  planCode: string;
  billingCycle: 'MONTHLY' | 'ANNUAL';
  creditPackCode: string;
  expectedAmountPaise: number;
  expectedPlanCredits: number;
  expectedTopUpCredits: number;
  expectedTotalCredits: number;
  status: string;
  claimToken: string;
  expiresAtUtc: string;
}

export interface CreatePaymentOrderRequestDto {
  planCode: string;
  billingCycle: 'MONTHLY' | 'ANNUAL';
  creditPackCode: string;
  autoRechargeEnabled: boolean;
  autoRechargeThreshold: number;
  autoRechargeAmount: number;
}

export interface RazorpayOrderResponseDto {
  registrationId: string;
  razorpayOrderId: string;
  razorpayKeyId: string;
  simulationModeEnabled: boolean;
  expectedAmountPaise: number;
  currency: string;
  planCode: string;
  billingCycle: 'MONTHLY' | 'ANNUAL';
  creditPackCode: string;
  expectedPlanCredits: number;
  expectedTopUpCredits: number;
  expectedTotalCredits: number;
  organizationName: string;
  adminEmail: string;
  adminPhone: string;
}

export interface OnboardingProvisioningStatusResponseDto {
  registrationId: string;
  organizationId: string | null;
  organizationName: string;
  tenantKey: string;
  tenantSchema: string;
  registrationStatus: string;
  paymentStatus: string;
  razorpayOrderId: string | null;
  razorpayPaymentId: string | null;
  verifiedVia: string | null;
  expectedAmountPaise: number;
  grantedTotalCredits: number;
  sagaStatus: string;
  currentStep: string;
  paymentAndWalletCommitted: boolean;
  coreSchemaReady: boolean;
  aiSchemaReady: boolean;
  integrationSchemaReady: boolean;
  retryCount: number;
  lastError: string | null;
  readyForAutoLogin: boolean;
}

/**
 * Zero-Trust Session Profile (in-memory only).
 * JWT Access & Refresh tokens live exclusively in HttpOnly cookies.
 */
export interface AuthSessionResponseDto {
  userScope: 'PLATFORM' | 'TENANT';
  userId: string;
  organizationId?: string | null;
  organizationName?: string | null;
  tenantKey?: string | null;
  tenantSchema?: string | null;
  industryType?: string | null;
  email: string;
  fullName: string;
  roles: string[];
  functionalities: string[];
  entitlements: string[];
  issuedAtUtc: string;
}

export interface CreditLedgerEntrySummaryResponseDto {
  id: string;
  entryType: string;
  creditDelta: number;
  balanceAfter: number;
  usageCategory: string;
  description: string;
  idempotencyKey: string;
  createdAtUtc: string;
}

export interface WorkspaceOverviewResponseDto {
  organizationId: string;
  organizationName: string;
  tenantKey: string;
  tenantSchema: string;
  industryType: string;
  organizationStatus: string;
  defaultTimezone: string;
  planCode: string;
  billingCycle: string;
  includedMonthlyCredits: number;
  maxAgentSeats: number;
  entitlements: string[];
  currentPeriodEndUtc: string;
  availableCredits: number;
  reservedCredits: number;
  lifetimeGrantedCredits: number;
  lifetimeConsumedCredits: number;
  autoRechargeEnabled: boolean;
  autoRechargeThreshold: number;
  autoRechargeAmount: number;
  recentLedgerEntries: CreditLedgerEntrySummaryResponseDto[];
  coreDatabaseSchemaProvisioned: boolean;
  aiKnowledgeSchemaProvisioned: boolean;
  integrationTunnelSchemaProvisioned: boolean;
  provisionedRolesCount: number;
  provisionedDepartmentsCount: number;
  provisionedSlaPoliciesCount: number;
  sampleDepartmentNames: string[];
  embeddedSdkQuickstartSnippet: string;
}

// =========================================================================
// Platform Control Plane — RBAC, Billing Catalog & Operations DTOs
// =========================================================================

export interface PlatformRoleMatrixItemDto {
  roleCode: string;
  displayName: string;
  description: string;
  defaultFunctionalities: string[];
}

export interface PlatformFunctionalityItemDto {
  code: string;
  moduleName: string;
  displayName: string;
  description: string;
}

export interface PlatformRbacCatalogResponseDto {
  roles: PlatformRoleMatrixItemDto[];
  functionalities: PlatformFunctionalityItemDto[];
}

export interface PlatformUserSummaryDto {
  id: string;
  fullName: string;
  email: string;
  roleCode: string;
  status: 'ACTIVE' | 'SUSPENDED';
  effectiveFunctionalityCount: number;
  customOverrideCount: number;
  lastLoginAtUtc: string | null;
  createdAtUtc: string | null;
}

export interface PlatformUserDetailDto {
  id: string;
  fullName: string;
  email: string;
  phone: string | null;
  roleCode: string;
  status: 'ACTIVE' | 'SUSPENDED';
  roleDefaultFunctionalities: string[];
  grantedFunctionalities: string[];
  revokedFunctionalities: string[];
  effectiveFunctionalities: string[];
  lastLoginAtUtc: string | null;
  createdAtUtc: string | null;
}

export interface CreatePlatformUserRequestDto {
  fullName: string;
  email: string;
  phone?: string;
  password: string;
  roleCode: string;
  grantedFunctionalities: string[];
  revokedFunctionalities: string[];
}

export interface UpdatePlatformUserAccessRequestDto {
  roleCode: string;
  status: 'ACTIVE' | 'SUSPENDED';
  grantedFunctionalities: string[];
  revokedFunctionalities: string[];
}

export interface AdminPlanDto extends PlanItemDto {
  sortOrder: number;
  isActive: boolean;
  updatedAtUtc: string | null;
}

export interface AdminCreditPackDto extends CreditPackItemDto {
  sortOrder: number;
  isActive: boolean;
  updatedAtUtc: string | null;
}

export interface AdminRateCardDto extends RateCardItemDto {
  isActive: boolean;
  updatedAtUtc: string | null;
}

export interface PaymentTransactionSummaryDto {
  id: string;
  registrationId: string | null;
  organizationId: string | null;
  razorpayOrderId: string;
  razorpayPaymentId: string | null;
  expectedAmountPaise: number;
  capturedAmountPaise: number | null;
  currency: string;
  status: string;
  verifiedVia: string | null;
  createdAtUtc: string | null;
}

export interface ServiceHealthItemDto {
  serviceId: string;
  instanceCount: number;
  status: string;
  endpoints: string[];
}

export interface PlatformOverviewDto {
  totalTenants: number;
  activeTenants: number;
  suspendedTenants: number;
  totalRegistrations: number;
  pendingOrFailedSagas: number;
  totalPlatformUsers: number;
  discoveredServices: ServiceHealthItemDto[];
  checkedAtUtc: string;
}

export interface TenantSummaryDto {
  id: string;
  name: string;
  tenantKey: string;
  tenantSchema: string;
  industryType: string;
  status: 'ACTIVE' | 'SUSPENDED' | string;
  isolationMode: string;
  defaultTimezone: string;
  planCode: string;
  billingCycle: string;
  availableCredits: number;
  createdAtUtc: string | null;
}

export interface SagaSummaryDto {
  id: string;
  registrationId: string;
  organizationId: string | null;
  tenantSchema: string;
  sagaStatus: string;
  currentStep: string;
  paymentAndWalletCommitted: boolean;
  coreSchemaReady: boolean;
  aiSchemaReady: boolean;
  integrationSchemaReady: boolean;
  retryCount: number;
  lastError: string | null;
  updatedAtUtc: string | null;
}

export interface OnboardingRegistrationSummaryDto {
  id: string;
  organizationName: string;
  tenantKey: string;
  industryType: string;
  adminEmail: string;
  planCode: string;
  billingCycle: string;
  creditPackCode: string;
  expectedAmountPaise: number;
  expectedTotalCredits: number;
  status: string;
  createdAtUtc: string | null;
}

// =========================================================================
// Phase 1 Platform Organization Lifecycle & Invitations DTOs
// =========================================================================

export type OrganizationLifecycleStatus = 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED' | 'PROVISIONING' | 'PROVISION_FAILED';

export interface RegisterOrganizationRequestDto {
  organizationName: string;
  tenantKey?: string;
  adminFullName: string;
  adminEmail: string;
  adminPhone?: string;
  industryType: string;
  defaultTimezone: string;
  defaultLanguage: string;
  planCode: string;
  billingCycle: 'MONTHLY' | 'ANNUAL';
  maxAgentSeats?: number;
  aiMonthlyLimitCredits?: number;
}

export interface UpdateOrganizationSubscriptionRequestDto {
  planCode: string;
  billingCycle: 'MONTHLY' | 'ANNUAL';
  maxAgentSeats: number;
  aiMonthlyLimitCredits: number;
  monthlyConversationLimit?: number;
  monthlyVoiceMinutesLimit?: number;
  monthlyWhatsappLimit?: number;
  monthlyEmailLimit?: number;
  storageLimitMb?: number;
  syncWalletToLimit?: boolean;
}

export interface OrganizationSummaryDto {
  organizationId: string;
  organizationName: string;
  tenantKey: string;
  tenantSchema: string;
  adminEmail: string | null;
  industryType: string;
  status: OrganizationLifecycleStatus | string;
  subscriptionId: string | null;
  planCode: string;
  billingCycle: string;
  maxAgentSeats: number;
  aiUsageLimitCredits: number;
  availableCredits: number;
  consumedCredits: number;
  createdAtUtc: string | null;
}

export interface OrganizationDetailDto {
  organizationId: string;
  organizationName: string;
  tenantKey: string;
  tenantSchema: string;
  adminEmail: string | null;
  industryType: string;
  isolationMode: string;
  status: OrganizationLifecycleStatus | string;
  suspendedReason: string | null;
  deactivatedAtUtc: string | null;
  defaultTimezone: string;
  defaultLanguage: string;
  subscriptionId: string | null;
  planCode: string;
  billingCycle: string;
  subscriptionStatus: string;
  maxAgentSeats: number;
  aiUsageLimitCredits: number;
  includedMonthlyCredits: number;
  monthlyConversationLimit?: number;
  monthlyVoiceMinutesLimit?: number;
  monthlyWhatsappLimit?: number;
  monthlyEmailLimit?: number;
  storageLimitMb?: number;
  entitlements: string[];
  currentPeriodEndUtc: string | null;
  availableCredits: number;
  reservedCredits: number;
  consumedCredits: number;
  activeStaffCount: number;
  coreSchemaReady: boolean;
  aiSchemaReady: boolean;
  integrationSchemaReady: boolean;
  latestInvitationStatus: string | null;
  latestInvitationEmail: string | null;
  invitationExpiresAtUtc: string | null;
  invitationToken?: string | null;
  invitationUrl?: string | null;
  createdAtUtc: string | null;
  updatedAtUtc: string | null;
}

export interface InvitationPreviewDto {
  organizationId: string;
  organizationName: string;
  tenantKey: string;
  email: string;
  fullName: string;
  roleCode: string;
  status: string;
  valid: boolean;
  expiresAtUtc: string;
}

export interface AcceptInviteRequestDto {
  token: string;
  password: string;
  fullName?: string;
}

export interface OrganizationUsageSummaryDto {
  organizationId: string;
  organizationName: string;
  tenantKey: string;
  usageMonth: string;
  planCode: string;
  billingCycle: string;
  activeAgents: number;
  maxAgentSeats: number;
  conversationsUsed: number;
  monthlyConversationLimit: number;
  aiTurnsUsed: number;
  aiTokensUsed: number;
  aiMonthlyLimitCredits: number;
  availableCredits: number;
  consumedCredits: number;
  voiceSecondsUsed: number;
  monthlyVoiceMinutesLimit: number;
  whatsappMessagesUsed: number;
  monthlyWhatsappLimit: number;
  emailMessagesUsed: number;
  monthlyEmailLimit: number;
  storageBytesUsed: number;
  storageLimitMb: number;
  currentPeriodEndUtc: string | null;
}
