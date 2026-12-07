package com.supportplatform.core.modules.tenant.saga;

import com.supportplatform.core.modules.tenant.entity.TenantProvisioningSagaLogEntity;
import com.supportplatform.core.modules.tenant.repository.TenantProvisioningSagaLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Self-Healing Background Provisioning Scheduler:
 * Automatically retries Phase B (3-DB schema provisioning) for any tenant whose payment
 * was already captured in Phase A but experienced a transient downstream gRPC/DB failure.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class SelfHealingProvisioningScheduler {

    private final TenantProvisioningSagaLogRepository sagaLogRepository;
    private final TenantProvisioningSagaOrchestrator sagaOrchestrator;

    @Scheduled(fixedDelayString = "${platform.provisioning.self-healing-interval-ms:10000}")
    public void retryFailedDataPlaneProvisioningSagas() {
        List<TenantProvisioningSagaLogEntity> retryableSagas =
                sagaLogRepository.findRetryableSagas(Instant.now(), PageRequest.of(0, 10));
        for (TenantProvisioningSagaLogEntity saga : retryableSagas) {
            log.info("Self-healing scheduler retrying Phase B provisioning for registrationId={}, tenantSchema={}, attempt={}",
                    saga.getRegistrationId(), saga.getTenantSchema(), saga.getRetryCount() + 1);
            try {
                sagaOrchestrator.executePhaseBDataPlaneProvisioning(saga.getRegistrationId());
            } catch (Exception e) {
                log.warn("Self-healing retry attempt failed for tenantSchema={}: {}", saga.getTenantSchema(), e.getMessage());
            }
        }
    }
}
