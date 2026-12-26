package com.supportplatform.core.modules.platformops.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.billing.entity.CreditWalletEntity;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.repository.CreditWalletRepository;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.iam.repository.RefreshTokenRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserRepository;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.OnboardingRegistrationSummaryDto;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.PlatformOverviewDto;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.SagaSummaryDto;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.ServiceHealthItemDto;
import com.supportplatform.core.modules.platformops.dto.response.PlatformOpsDtos.TenantSummaryDto;
import com.supportplatform.core.modules.tenant.entity.OnboardingRegistrationEntity;
import com.supportplatform.core.modules.tenant.entity.OrganizationEntity;
import com.supportplatform.core.modules.tenant.entity.TenantProvisioningSagaLogEntity;
import com.supportplatform.core.modules.tenant.repository.OnboardingRegistrationRepository;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.tenant.repository.TenantProvisioningSagaLogRepository;
import com.supportplatform.core.modules.tenant.saga.TenantProvisioningSagaOrchestrator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@Slf4j
@RequiredArgsConstructor
public class PlatformOpsService {

    private final OrganizationRepository organizationRepository;
    private final OnboardingRegistrationRepository registrationRepository;
    private final TenantProvisioningSagaLogRepository sagaLogRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final CreditWalletRepository creditWalletRepository;
    private final PlatformUserRepository platformUserRepository;
    private final TenantProvisioningSagaOrchestrator sagaOrchestrator;
    private final ObjectProvider<DiscoveryClient> discoveryClientProvider;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private RefreshTokenRepository refreshTokenRepository;

    private static final List<String> EXPECTED_CORE_SERVICES = List.of(
            "api-gateway-service",
            "core-platform-service",
            "ai-rag-policy-service",
            "integration-tunnel-service",
            "voice-streaming-service"
    );

    private volatile java.net.http.HttpClient healthHttpClient;

    private java.net.http.HttpClient getHealthHttpClient() {
        java.net.http.HttpClient client = this.healthHttpClient;
        if (client == null) {
            client = java.net.http.HttpClient.newBuilder()
                    .connectTimeout(java.time.Duration.ofMillis(800))
                    .build();
            this.healthHttpClient = client;
        }
        return client;
    }

    @Transactional(readOnly = true)
    public PlatformOverviewDto getPlatformOverview() {
        long totalTenants = organizationRepository.count();
        long activeTenants = organizationRepository.countByStatusIgnoreCase("ACTIVE");
        long suspendedTenants = organizationRepository.countByStatusIgnoreCase("SUSPENDED");
        long pendingOrFailedSagas = sagaLogRepository.countBySagaStatusNotIgnoreCase("COMPLETED");

        List<ServiceHealthItemDto> discoveredServices = probeLiveServiceHealth();

        return PlatformOverviewDto.builder()
                .totalTenants(totalTenants)
                .activeTenants(activeTenants)
                .suspendedTenants(suspendedTenants)
                .totalRegistrations(registrationRepository.count())
                .pendingOrFailedSagas(pendingOrFailedSagas)
                .totalPlatformUsers(platformUserRepository.count())
                .discoveredServices(discoveredServices)
                .checkedAtUtc(Instant.now().toString())
                .build();
    }

    public List<ServiceHealthItemDto> probeLiveServiceHealth() {
        DiscoveryClient discoveryClient = discoveryClientProvider.getIfAvailable();
        java.util.LinkedHashSet<String> allServiceIds = new java.util.LinkedHashSet<>(EXPECTED_CORE_SERVICES);
        if (discoveryClient != null) {
            for (String svc : discoveryClient.getServices()) {
                if (svc != null && !svc.isBlank()) {
                    allServiceIds.add(svc.toLowerCase());
                }
            }
        }

        List<java.util.concurrent.CompletableFuture<ServiceHealthItemDto>> futures = allServiceIds.stream()
                .map(serviceId -> java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    List<ServiceInstance> instances = discoveryClient != null
                            ? discoveryClient.getInstances(serviceId)
                            : List.of();
                    if (instances == null || instances.isEmpty()) {
                        return ServiceHealthItemDto.builder()
                                .serviceId(serviceId)
                                .instanceCount(0)
                                .status("DOWN")
                                .endpoints(List.of())
                                .build();
                    }
                    List<String> healthyEndpoints = new ArrayList<>();
                    for (ServiceInstance inst : instances) {
                        if (isInstanceLive(inst)) {
                            healthyEndpoints.add(inst.getHost() + ":" + inst.getPort());
                        }
                    }
                    return ServiceHealthItemDto.builder()
                            .serviceId(serviceId)
                            .instanceCount(healthyEndpoints.size())
                            .status(healthyEndpoints.isEmpty() ? "DOWN" : "UP")
                            .endpoints(healthyEndpoints)
                            .build();
                }))
                .toList();

        return futures.stream()
                .map(java.util.concurrent.CompletableFuture::join)
                .toList();
    }

    private boolean isInstanceLive(ServiceInstance instance) {
        try {
            String baseUri = instance.getUri().toString().replaceAll("/$", "");
            java.net.http.HttpRequest req = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(baseUri + "/actuator/health"))
                    .timeout(java.time.Duration.ofMillis(900))
                    .GET()
                    .build();
            java.net.http.HttpResponse<String> resp = getHealthHttpClient().send(
                    req, java.net.http.HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() >= 200 && resp.statusCode() < 300;
        } catch (Exception ex) {
            log.debug("Live health probe failed for {} ({}:{}): {}",
                    instance.getServiceId(), instance.getHost(), instance.getPort(), ex.getMessage());
            return false;
        }
    }

    @Transactional(readOnly = true)
    public PagedResponse<TenantSummaryDto> listTenants(int page, int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<OrganizationEntity> orgPage = organizationRepository.findAll(pageable);

        List<OrganizationEntity> orgs = orgPage.getContent();
        if (orgs.isEmpty()) {
            return PagedResponse.of(orgPage, List.of());
        }

        List<UUID> orgIds = orgs.stream().map(OrganizationEntity::getId).toList();
        Map<UUID, SubscriptionEntity> subsByOrg = subscriptionRepository.findByOrganizationIdIn(orgIds).stream()
                .collect(Collectors.toMap(SubscriptionEntity::getOrganizationId, Function.identity(), (a, b) -> a));
        Map<UUID, CreditWalletEntity> walletsByOrg = creditWalletRepository.findByOrganizationIdIn(orgIds).stream()
                .collect(Collectors.toMap(CreditWalletEntity::getOrganizationId, Function.identity(), (a, b) -> a));

        List<TenantSummaryDto> items = orgs.stream()
                .map(org -> {
                    SubscriptionEntity sub = subsByOrg.get(org.getId());
                    CreditWalletEntity wallet = walletsByOrg.get(org.getId());
                    return TenantSummaryDto.builder()
                            .id(org.getId())
                            .name(org.getName())
                            .tenantKey(org.getTenantKey())
                            .tenantSchema(org.getTenantSchema())
                            .industryType(org.getIndustryType())
                            .status(org.getStatus())
                            .isolationMode(org.getIsolationMode())
                            .defaultTimezone(org.getDefaultTimezone())
                            .planCode(sub != null ? sub.getPlanCode() : "N/A")
                            .billingCycle(sub != null ? sub.getBillingCycle() : "N/A")
                            .availableCredits(wallet != null ? wallet.getAvailableCredits() : java.math.BigDecimal.ZERO)
                            .createdAtUtc(org.getCreatedAt() != null ? org.getCreatedAt().toString() : null)
                            .build();
                })
                .toList();

        return PagedResponse.of(orgPage, items);
    }

    @Transactional
    public TenantSummaryDto updateTenantStatus(UUID organizationId, String newStatus) {
        String normalized = newStatus != null ? newStatus.trim().toUpperCase() : "";
        if (!"ACTIVE".equals(normalized) && !"SUSPENDED".equals(normalized) && !"DEACTIVATED".equals(normalized)) {
            throw new ApiException("Tenant status must be ACTIVE, SUSPENDED, or DEACTIVATED.", HttpStatus.BAD_REQUEST);
        }

        OrganizationEntity org = organizationRepository.findById(organizationId)
                .orElseThrow(() -> new ApiException("Organization not found.", HttpStatus.NOT_FOUND));
        org.setStatus(normalized);
        if ("ACTIVE".equals(normalized)) {
            org.setSuspendedReason(null);
            org.setDeactivatedAt(null);
        } else {
            if ("DEACTIVATED".equals(normalized)) {
                org.setDeactivatedAt(Instant.now());
            }
            if (refreshTokenRepository != null) {
                refreshTokenRepository.revokeAllForOrganization(org.getId(), Instant.now());
            }
        }
        organizationRepository.save(org);

        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(org.getId()).orElse(null);
        CreditWalletEntity wallet = creditWalletRepository.findByOrganizationId(org.getId()).orElse(null);
        log.info("Updated tenant status: orgId={}, tenantKey={}, status={}", org.getId(), org.getTenantKey(), normalized);

        return TenantSummaryDto.builder()
                .id(org.getId())
                .name(org.getName())
                .tenantKey(org.getTenantKey())
                .tenantSchema(org.getTenantSchema())
                .industryType(org.getIndustryType())
                .status(org.getStatus())
                .isolationMode(org.getIsolationMode())
                .defaultTimezone(org.getDefaultTimezone())
                .planCode(sub != null ? sub.getPlanCode() : "N/A")
                .billingCycle(sub != null ? sub.getBillingCycle() : "N/A")
                .availableCredits(wallet != null ? wallet.getAvailableCredits() : java.math.BigDecimal.ZERO)
                .createdAtUtc(org.getCreatedAt() != null ? org.getCreatedAt().toString() : null)
                .build();
    }

    @Transactional(readOnly = true)
    public PagedResponse<SagaSummaryDto> listSagas(int page, int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "updatedAt"));
        Page<TenantProvisioningSagaLogEntity> sagaPage = sagaLogRepository.findAll(pageable);

        List<SagaSummaryDto> items = sagaPage.getContent().stream()
                .map(this::toSagaDto)
                .toList();

        return PagedResponse.of(sagaPage, items);
    }

    public SagaSummaryDto retrySaga(UUID registrationId) {
        TenantProvisioningSagaLogEntity saga = sagaLogRepository.findByRegistrationId(registrationId)
                .orElseThrow(() -> new ApiException("Provisioning saga not found for registrationId.", HttpStatus.NOT_FOUND));
        if (!Boolean.TRUE.equals(saga.getPaymentAndWalletCommitted())) {
            throw new ApiException("Cannot retry provisioning before payment & wallet commit.", HttpStatus.BAD_REQUEST);
        }
        sagaOrchestrator.executePhaseBDataPlaneProvisioning(registrationId);
        TenantProvisioningSagaLogEntity refreshed = sagaLogRepository.findByRegistrationId(registrationId).orElseThrow();
        return toSagaDto(refreshed);
    }

    @Transactional(readOnly = true)
    public PagedResponse<OnboardingRegistrationSummaryDto> listOnboardingRegistrations(int page, int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<OnboardingRegistrationEntity> regPage = registrationRepository.findAll(pageable);

        List<OnboardingRegistrationSummaryDto> items = regPage.getContent().stream()
                .map(r -> OnboardingRegistrationSummaryDto.builder()
                        .id(r.getId())
                        .organizationName(r.getOrganizationName())
                        .tenantKey(r.getTenantKey())
                        .industryType(r.getIndustryType())
                        .adminEmail(r.getAdminEmail())
                        .planCode(r.getPlanCode())
                        .billingCycle(r.getBillingCycle())
                        .creditPackCode(r.getCreditPackCode())
                        .expectedAmountPaise(r.getExpectedAmountPaise())
                        .expectedTotalCredits(r.getExpectedTotalCredits())
                        .status(r.getStatus())
                        .createdAtUtc(r.getCreatedAt() != null ? r.getCreatedAt().toString() : null)
                        .build())
                .toList();

        return PagedResponse.of(regPage, items);
    }

    private SagaSummaryDto toSagaDto(TenantProvisioningSagaLogEntity s) {
        return SagaSummaryDto.builder()
                .id(s.getId())
                .registrationId(s.getRegistrationId())
                .organizationId(s.getOrganizationId())
                .tenantSchema(s.getTenantSchema())
                .sagaStatus(s.getSagaStatus())
                .currentStep(s.getCurrentStep())
                .paymentAndWalletCommitted(s.getPaymentAndWalletCommitted())
                .coreSchemaReady(s.getCoreSchemaReady())
                .aiSchemaReady(s.getAiSchemaReady())
                .integrationSchemaReady(s.getIntegrationSchemaReady())
                .retryCount(s.getRetryCount())
                .lastError(s.getLastError())
                .updatedAtUtc(s.getUpdatedAt() != null ? s.getUpdatedAt().toString() : null)
                .build();
    }
}
