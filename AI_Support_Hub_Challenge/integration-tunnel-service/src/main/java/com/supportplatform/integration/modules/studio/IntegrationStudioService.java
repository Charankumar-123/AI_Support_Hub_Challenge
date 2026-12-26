package com.supportplatform.integration.modules.studio;

import com.supportplatform.integration.global.security.TenantJwtPrincipal;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.ConnectorSummaryDto;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.CreateIntegrationRequestDto;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.CreateMappingRequestDto;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.IntegrationMappingDto;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.IntegrationSummaryDto;
import com.supportplatform.integration.modules.studio.IntegrationStudioDtos.RegisterConnectorRequestDto;
import com.supportplatform.integration.modules.studio.entity.ConnectorEntity;
import com.supportplatform.integration.modules.studio.entity.IntegrationEntity;
import com.supportplatform.integration.modules.studio.entity.IntegrationMappingEntity;
import com.supportplatform.integration.modules.studio.repository.ConnectorRepository;
import com.supportplatform.integration.modules.studio.repository.IntegrationMappingRepository;
import com.supportplatform.integration.modules.studio.repository.IntegrationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/**
 * 100% JPA Repository-backed Integration Studio Service.
 * Tenant schema isolation is enforced transparently by TenantContextHolder + Hibernate MultiTenantConnectionProvider.
 */
@Service
@RequiredArgsConstructor
public class IntegrationStudioService {

    private final IntegrationRepository integrationRepository;
    private final IntegrationMappingRepository mappingRepository;
    private final ConnectorRepository connectorRepository;

    @Transactional(readOnly = true)
    public List<IntegrationSummaryDto> listIntegrations(TenantJwtPrincipal principal) {
        return integrationRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toIntegrationDto)
                .toList();
    }

    @Transactional
    public IntegrationSummaryDto createIntegration(TenantJwtPrincipal principal, CreateIntegrationRequestDto req) {
        String sdkKeyId = "sdk_" + principal.getTenantKey() + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        IntegrationEntity saved = integrationRepository.save(IntegrationEntity.builder()
                .id(UUID.randomUUID())
                .name(req.getName().trim())
                .integrationType(req.getIntegrationType().trim().toUpperCase())
                .authStrategy(req.getAuthStrategy().trim().toUpperCase())
                .transportMode(req.getTransportMode().trim().toUpperCase())
                .sdkKeyId(sdkKeyId)
                .healthStatus("READY_FOR_BOOT_SYNC")
                .baseUrl(req.getBaseUrl() != null && !req.getBaseUrl().isBlank() ? req.getBaseUrl().trim() : null)
                .build());
        return toIntegrationDto(saved);
    }

    @Transactional
    public IntegrationSummaryDto rotateSdkKey(TenantJwtPrincipal principal, UUID integrationId) {
        IntegrationEntity entity = integrationRepository.findById(integrationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Integration not found."));
        entity.setSdkKeyId("sdk_" + principal.getTenantKey() + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        return toIntegrationDto(integrationRepository.save(entity));
    }

    @Transactional
    public IntegrationSummaryDto testIntegration(TenantJwtPrincipal principal, UUID integrationId) {
        IntegrationEntity entity = integrationRepository.findById(integrationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Integration not found."));
        String nextStatus = (entity.getBaseUrl() != null && !entity.getBaseUrl().isBlank())
                || "EMBEDDED_SDK".equalsIgnoreCase(entity.getIntegrationType())
                ? "HEALTHY"
                : "NEEDS_BASE_URL";
        entity.setHealthStatus(nextStatus);
        return toIntegrationDto(integrationRepository.save(entity));
    }

    @Transactional(readOnly = true)
    public List<IntegrationMappingDto> listMappings(TenantJwtPrincipal principal, UUID integrationId) {
        return mappingRepository.findByIntegrationIdOrderByCreatedAtDesc(integrationId).stream()
                .map(this::toMappingDto)
                .toList();
    }

    @Transactional
    public IntegrationMappingDto createMapping(TenantJwtPrincipal principal, UUID integrationId, CreateMappingRequestDto req) {
        IntegrationMappingEntity saved = mappingRepository.save(IntegrationMappingEntity.builder()
                .id(UUID.randomUUID())
                .integrationId(integrationId)
                .toolName(req.getToolName().trim().toLowerCase())
                .executionMode(req.getExecutionMode().trim().toUpperCase())
                .authStrategy(req.getAuthStrategy().trim().toUpperCase())
                .endpointOrAction(req.getEndpointOrAction().trim())
                .httpMethod(req.getHttpMethod() != null && !req.getHttpMethod().isBlank()
                        ? req.getHttpMethod().trim().toUpperCase()
                        : "GET")
                .requestTransformTemplate(req.getRequestTransformTemplate())
                .responseTransformTemplate(req.getResponseTransformTemplate())
                .build());
        return toMappingDto(saved);
    }

    @Transactional(readOnly = true)
    public List<ConnectorSummaryDto> listConnectors(TenantJwtPrincipal principal) {
        return connectorRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(this::toConnectorDto)
                .toList();
    }

    @Transactional
    public ConnectorSummaryDto registerConnector(TenantJwtPrincipal principal, RegisterConnectorRequestDto req) {
        String secretRef = req.getSecretReference().trim();
        if (!secretRef.startsWith("vault://") && !secretRef.startsWith("env://")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Secret reference must be a logical reference (vault://... or env://...), never a raw secret.");
        }
        UUID integrationId = req.getIntegrationId();
        if (integrationId == null) {
            integrationId = integrationRepository.findFirstByOrderByCreatedAtAsc()
                    .map(IntegrationEntity::getId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Create an integration first."));
        }

        ConnectorEntity saved = connectorRepository.save(ConnectorEntity.builder()
                .id(UUID.randomUUID())
                .integrationId(integrationId)
                .connectorName(req.getConnectorName().trim())
                .transportProtocol(req.getTransportProtocol().trim().toUpperCase())
                .status("AWAITING_HANDSHAKE")
                .secretReference(secretRef)
                .build());
        return toConnectorDto(saved);
    }

    private IntegrationSummaryDto toIntegrationDto(IntegrationEntity i) {
        return IntegrationSummaryDto.builder()
                .id(i.getId())
                .name(i.getName())
                .integrationType(i.getIntegrationType())
                .authStrategy(i.getAuthStrategy())
                .transportMode(i.getTransportMode())
                .sdkKeyId(i.getSdkKeyId())
                .healthStatus(i.getHealthStatus())
                .baseUrl(i.getBaseUrl())
                .mappingCount((int) mappingRepository.countByIntegrationId(i.getId()))
                .updatedAtUtc(i.getUpdatedAt() != null ? i.getUpdatedAt().toString() : null)
                .build();
    }

    private IntegrationMappingDto toMappingDto(IntegrationMappingEntity m) {
        return IntegrationMappingDto.builder()
                .id(m.getId())
                .integrationId(m.getIntegrationId())
                .toolName(m.getToolName())
                .executionMode(m.getExecutionMode())
                .authStrategy(m.getAuthStrategy())
                .endpointOrAction(m.getEndpointOrAction())
                .httpMethod(m.getHttpMethod())
                .requestTransformTemplate(m.getRequestTransformTemplate())
                .responseTransformTemplate(m.getResponseTransformTemplate())
                .createdAtUtc(m.getCreatedAt() != null ? m.getCreatedAt().toString() : null)
                .build();
    }

    private ConnectorSummaryDto toConnectorDto(ConnectorEntity c) {
        return ConnectorSummaryDto.builder()
                .id(c.getId())
                .integrationId(c.getIntegrationId())
                .connectorName(c.getConnectorName())
                .transportProtocol(c.getTransportProtocol())
                .status(c.getStatus())
                .secretReference(c.getSecretReference())
                .lastHeartbeatAtUtc(c.getLastHeartbeatAt() != null ? c.getLastHeartbeatAt().toString() : null)
                .build();
    }
}
