package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.billing.entity.SubscriptionEntity;
import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.CreateTenantUserRequestDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.FunctionalityItemDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.RoleMatrixItemDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.TenantRbacCatalogDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.TenantUserDetailDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.TenantUserSummaryDto;
import com.supportplatform.core.modules.workspace.dto.TenantIamDtos.UpdateTenantUserAccessRequestDto;
import com.supportplatform.core.modules.workspace.entity.DepartmentEntity;
import com.supportplatform.core.modules.workspace.entity.TenantAuditLogEntity;
import com.supportplatform.core.modules.workspace.entity.TenantRoleFunctionalityEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserFunctionalityOverrideEntity;
import com.supportplatform.core.modules.workspace.entity.UserDepartmentAssignmentEntity;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import com.supportplatform.core.modules.workspace.repository.TenantFunctionalityRepository;
import com.supportplatform.core.modules.workspace.repository.TenantRoleFunctionalityRepository;
import com.supportplatform.core.modules.workspace.repository.TenantRoleRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserFunctionalityOverrideRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.UserDepartmentAssignmentRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * 100% JPA Repository-backed Tenant RBAC & Staff User Management Service.
 * Active tenant schema is transparently switched via TenantContextHolder + Hibernate MultiTenantConnectionProvider.
 */
@Service
@RequiredArgsConstructor
public class TenantRbacService {

    private final TenantRoleRepository roleRepository;
    private final TenantFunctionalityRepository functionalityRepository;
    private final TenantRoleFunctionalityRepository roleFunctionalityRepository;
    private final TenantUserRepository userRepository;
    private final TenantUserFunctionalityOverrideRepository overrideRepository;
    private final UserDepartmentAssignmentRepository deptAssignmentRepository;
    private final DepartmentRepository departmentRepository;
    private final TenantAuditLogRepository auditLogRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshTokenService refreshTokenService;

    @Transactional(readOnly = true)
    public List<String> getRoleDefaultFunctionalities(String roleCode) {
        return roleFunctionalityRepository.findByRoleCodeOrderByFunctionalityCodeAsc(roleCode).stream()
                .map(TenantRoleFunctionalityEntity::getFunctionalityCode)
                .toList();
    }

    /**
     * Computes live Effective Tenant Functionalities in the active TenantContextHolder schema:
     * (RoleDefaults UNION UserGrants) MINUS UserRevokes
     */
    @Transactional(readOnly = true)
    public List<String> computeEffectiveFunctionalities(UUID userId, String roleCode) {
        Set<String> effective = new LinkedHashSet<>(getRoleDefaultFunctionalities(roleCode));
        List<TenantUserFunctionalityOverrideEntity> overrides = overrideRepository.findByUserId(userId);

        for (TenantUserFunctionalityOverrideEntity ov : overrides) {
            if ("GRANT".equalsIgnoreCase(ov.getOverrideType())) {
                effective.add(ov.getFunctionalityCode());
            }
        }
        for (TenantUserFunctionalityOverrideEntity ov : overrides) {
            if ("REVOKE".equalsIgnoreCase(ov.getOverrideType())) {
                effective.remove(ov.getFunctionalityCode());
            }
        }
        List<String> sorted = new ArrayList<>(effective);
        Collections.sort(sorted);
        return sorted;
    }

    @Transactional(readOnly = true)
    public TenantRbacCatalogDto getRbacCatalog(AuthenticatedUserPrincipal principal) {
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Subscription not found for organization.", HttpStatus.NOT_FOUND));

        long activeStaffCount = userRepository.countByStatus("ACTIVE");

        List<RoleMatrixItemDto> roles = roleRepository.findAllByOrderByRoleCodeAsc().stream()
                .map(r -> RoleMatrixItemDto.builder()
                        .roleCode(r.getRoleCode())
                        .displayName(r.getDisplayName())
                        .description(r.getDescription())
                        .defaultFunctionalities(getRoleDefaultFunctionalities(r.getRoleCode()))
                        .build())
                .toList();

        List<FunctionalityItemDto> funcs = functionalityRepository.findAllByOrderBySortOrderAsc().stream()
                .map(f -> FunctionalityItemDto.builder()
                        .code(f.getCode())
                        .moduleName(f.getModuleName())
                        .displayName(f.getDisplayName())
                        .description(f.getDescription())
                        .build())
                .toList();

        return TenantRbacCatalogDto.builder()
                .activeStaffCount((int) activeStaffCount)
                .maxAgentSeats(sub.getMaxAgentSeats())
                .roles(roles)
                .functionalities(funcs)
                .build();
    }

    @Transactional(readOnly = true)
    public PagedResponse<TenantUserSummaryDto> listTenantUsers(AuthenticatedUserPrincipal principal, int page, int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Page<TenantUserEntity> userPage = userRepository.findAll(
                PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt")));

        Map<UUID, String> deptNameMap = departmentRepository.findAll().stream()
                .collect(Collectors.toMap(DepartmentEntity::getId, DepartmentEntity::getName));

        List<TenantUserSummaryDto> items = userPage.getContent().stream()
                .map(u -> {
                    List<String> effective = computeEffectiveFunctionalities(u.getId(), u.getRoleCode());
                    long overrideCount = overrideRepository.countByUserId(u.getId());
                    List<String> deptNames = deptAssignmentRepository.findByUserId(u.getId()).stream()
                            .map(a -> deptNameMap.getOrDefault(a.getDepartmentId(), "Department"))
                            .sorted()
                            .toList();

                    return TenantUserSummaryDto.builder()
                            .id(u.getId())
                            .fullName(u.getFullName())
                            .email(u.getEmail())
                            .phone(u.getPhone())
                            .roleCode(u.getRoleCode())
                            .status(u.getStatus())
                            .effectiveFunctionalityCount(effective.size())
                            .customOverrideCount((int) overrideCount)
                            .departmentNames(deptNames)
                            .lastLoginAtUtc(u.getLastLoginAt() != null ? u.getLastLoginAt().toString() : null)
                            .createdAtUtc(u.getCreatedAt() != null ? u.getCreatedAt().toString() : null)
                            .build();
                })
                .toList();

        return PagedResponse.of(userPage, items);
    }

    @Transactional(readOnly = true)
    public TenantUserDetailDto getTenantUserDetail(AuthenticatedUserPrincipal principal, UUID userId) {
        TenantUserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Tenant staff user not found.", HttpStatus.NOT_FOUND));
        return toDetailDto(user);
    }

    @Transactional
    public TenantUserDetailDto createTenantUser(AuthenticatedUserPrincipal principal, CreateTenantUserRequestDto req) {
        SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(principal.getOrganizationId())
                .orElseThrow(() -> new ApiException("Subscription not found.", HttpStatus.NOT_FOUND));

        long activeStaff = userRepository.countByStatus("ACTIVE");
        if (activeStaff >= sub.getMaxAgentSeats()) {
            throw new ApiException(
                    "Seat limit reached (" + activeStaff + "/" + sub.getMaxAgentSeats() + " active seats for "
                            + sub.getPlanCode() + " plan). Upgrade your plan or suspend an inactive user.",
                    HttpStatus.CONFLICT);
        }

        String normalizedEmail = req.getEmail().trim().toLowerCase();
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException("A staff user with this email already exists in your organization.", HttpStatus.CONFLICT);
        }

        String roleCode = req.getRoleCode().trim().toUpperCase();
        validateRoleExists(roleCode);
        validateFunctionalitiesExist(req.getGrantedFunctionalities());
        validateFunctionalitiesExist(req.getRevokedFunctionalities());

        TenantUserEntity saved = userRepository.save(TenantUserEntity.builder()
                .id(UUID.randomUUID())
                .email(normalizedEmail)
                .fullName(req.getFullName().trim())
                .phone(req.getPhone() != null ? req.getPhone().trim() : null)
                .passwordHash(passwordEncoder.encode(req.getPassword()))
                .roleCode(roleCode)
                .status("ACTIVE")
                .build());

        saveOverrides(saved.getId(), roleCode, req.getGrantedFunctionalities(), req.getRevokedFunctionalities(), principal.getUserId());
        saveDepartmentAssignments(saved.getId(), req.getDepartmentIds());
        writeAuditLog(principal, "TENANT_USER_CREATED", "user:" + normalizedEmail, "Created staff user with role=" + roleCode);

        return toDetailDto(saved);
    }

    @Transactional
    public TenantUserDetailDto updateTenantUserAccess(
            AuthenticatedUserPrincipal principal, UUID userId, UpdateTenantUserAccessRequestDto req) {
        TenantUserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Tenant staff user not found.", HttpStatus.NOT_FOUND));

        String newRole = req.getRoleCode().trim().toUpperCase();
        String newStatus = req.getStatus().trim().toUpperCase();
        if (!"ACTIVE".equals(newStatus) && !"SUSPENDED".equals(newStatus)) {
            throw new ApiException("Status must be ACTIVE or SUSPENDED.", HttpStatus.BAD_REQUEST);
        }
        if (userId.equals(principal.getUserId()) && "SUSPENDED".equals(newStatus)) {
            throw new ApiException("You cannot suspend your own organization admin account.", HttpStatus.BAD_REQUEST);
        }

        if (!"ACTIVE".equalsIgnoreCase(user.getStatus()) && "ACTIVE".equals(newStatus)) {
            SubscriptionEntity sub = subscriptionRepository.findByOrganizationId(principal.getOrganizationId()).orElseThrow();
            if (userRepository.countByStatus("ACTIVE") >= sub.getMaxAgentSeats()) {
                throw new ApiException("Cannot reactivate user: seat limit (" + sub.getMaxAgentSeats() + ") reached.", HttpStatus.CONFLICT);
            }
        }

        validateRoleExists(newRole);
        validateFunctionalitiesExist(req.getGrantedFunctionalities());
        validateFunctionalitiesExist(req.getRevokedFunctionalities());

        user.setRoleCode(newRole);
        user.setStatus(newStatus);
        userRepository.save(user);

        overrideRepository.deleteByUserId(userId);
        overrideRepository.flush();
        saveOverrides(userId, newRole, req.getGrantedFunctionalities(), req.getRevokedFunctionalities(), principal.getUserId());

        if (req.getDepartmentIds() != null) {
            deptAssignmentRepository.deleteByUserId(userId);
            deptAssignmentRepository.flush();
            saveDepartmentAssignments(userId, req.getDepartmentIds());
        }

        refreshTokenService.revokeAllSessionsForUser(userId, "TENANT");
        writeAuditLog(principal, "TENANT_USER_ACCESS_UPDATED", "user:" + user.getEmail(),
                "Updated role=" + newRole + ", status=" + newStatus);

        return toDetailDto(user);
    }

    private void saveOverrides(
            UUID userId, String roleCode, List<String> granted, List<String> revoked, UUID actorId) {
        Set<String> defaults = new LinkedHashSet<>(getRoleDefaultFunctionalities(roleCode));
        if (granted != null) {
            for (String code : granted) {
                String normalized = code.trim().toUpperCase();
                if (!defaults.contains(normalized)) {
                    overrideRepository.save(TenantUserFunctionalityOverrideEntity.builder()
                            .id(UUID.randomUUID())
                            .userId(userId)
                            .functionalityCode(normalized)
                            .overrideType("GRANT")
                            .grantedByUserId(actorId)
                            .build());
                }
            }
        }
        if (revoked != null) {
            for (String code : revoked) {
                String normalized = code.trim().toUpperCase();
                if (defaults.contains(normalized)) {
                    overrideRepository.save(TenantUserFunctionalityOverrideEntity.builder()
                            .id(UUID.randomUUID())
                            .userId(userId)
                            .functionalityCode(normalized)
                            .overrideType("REVOKE")
                            .grantedByUserId(actorId)
                            .build());
                }
            }
        }
    }

    private void saveDepartmentAssignments(UUID userId, List<UUID> departmentIds) {
        if (departmentIds == null || departmentIds.isEmpty()) return;
        for (UUID deptId : departmentIds) {
            deptAssignmentRepository.save(UserDepartmentAssignmentEntity.builder()
                    .id(UUID.randomUUID())
                    .userId(userId)
                    .departmentId(deptId)
                    .build());
        }
    }

    private void validateRoleExists(String roleCode) {
        if (!roleRepository.existsByRoleCode(roleCode)) {
            throw new ApiException("Unknown tenant role code: " + roleCode, HttpStatus.BAD_REQUEST);
        }
    }

    private void validateFunctionalitiesExist(List<String> codes) {
        if (codes == null || codes.isEmpty()) return;
        for (String code : codes) {
            String normalized = code != null ? code.trim().toUpperCase() : "";
            if (!functionalityRepository.existsById(normalized)) {
                throw new ApiException("Unknown tenant functionality code: " + code, HttpStatus.BAD_REQUEST);
            }
        }
    }

    private TenantUserDetailDto toDetailDto(TenantUserEntity user) {
        List<String> roleDefaults = getRoleDefaultFunctionalities(user.getRoleCode());
        List<TenantUserFunctionalityOverrideEntity> overrides = overrideRepository.findByUserId(user.getId());
        List<String> grants = overrides.stream()
                .filter(o -> "GRANT".equalsIgnoreCase(o.getOverrideType()))
                .map(TenantUserFunctionalityOverrideEntity::getFunctionalityCode)
                .sorted().toList();
        List<String> revokes = overrides.stream()
                .filter(o -> "REVOKE".equalsIgnoreCase(o.getOverrideType()))
                .map(TenantUserFunctionalityOverrideEntity::getFunctionalityCode)
                .sorted().toList();
        List<String> effective = computeEffectiveFunctionalities(user.getId(), user.getRoleCode());
        List<UUID> deptIds = deptAssignmentRepository.findByUserId(user.getId()).stream()
                .map(UserDepartmentAssignmentEntity::getDepartmentId).toList();

        return TenantUserDetailDto.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .roleCode(user.getRoleCode())
                .status(user.getStatus())
                .departmentIds(deptIds)
                .roleDefaultFunctionalities(roleDefaults)
                .grantedFunctionalities(grants)
                .revokedFunctionalities(revokes)
                .effectiveFunctionalities(effective)
                .lastLoginAtUtc(user.getLastLoginAt() != null ? user.getLastLoginAt().toString() : null)
                .createdAtUtc(user.getCreatedAt() != null ? user.getCreatedAt().toString() : null)
                .build();
    }

    private void writeAuditLog(AuthenticatedUserPrincipal actor, String action, String resource, String details) {
        auditLogRepository.save(TenantAuditLogEntity.builder()
                .id(UUID.randomUUID())
                .actorId(actor.getUserId().toString())
                .actorRole(actor.getRoles() != null && !actor.getRoles().isEmpty() ? actor.getRoles().get(0) : "ORG_ADMIN")
                .actionType(action)
                .targetResource(resource)
                .outcome("SUCCEEDED")
                .traceId(MDC.get("traceId"))
                .details(details)
                .build());
    }
}
