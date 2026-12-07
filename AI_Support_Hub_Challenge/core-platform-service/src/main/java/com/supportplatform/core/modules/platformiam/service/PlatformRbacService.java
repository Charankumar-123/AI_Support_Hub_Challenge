package com.supportplatform.core.modules.platformiam.service;

import com.supportplatform.core.global.dto.response.PagedResponse;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.platformiam.dto.request.CreatePlatformUserRequestDto;
import com.supportplatform.core.modules.platformiam.dto.request.UpdatePlatformUserAccessRequestDto;
import com.supportplatform.core.modules.platformiam.dto.response.PlatformRbacCatalogResponseDto;
import com.supportplatform.core.modules.platformiam.dto.response.PlatformUserDetailResponseDto;
import com.supportplatform.core.modules.platformiam.dto.response.PlatformUserSummaryResponseDto;
import com.supportplatform.core.modules.platformiam.entity.PlatformFunctionalityEntity;
import com.supportplatform.core.modules.platformiam.entity.PlatformRoleEntity;
import com.supportplatform.core.modules.platformiam.entity.PlatformRoleFunctionalityEntity;
import com.supportplatform.core.modules.platformiam.entity.PlatformUserEntity;
import com.supportplatform.core.modules.platformiam.entity.PlatformUserFunctionalityOverrideEntity;
import com.supportplatform.core.modules.platformiam.repository.PlatformFunctionalityRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformRoleFunctionalityRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformRoleRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserFunctionalityOverrideRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class PlatformRbacService {

    private final PlatformUserRepository platformUserRepository;
    private final PlatformRoleRepository platformRoleRepository;
    private final PlatformFunctionalityRepository platformFunctionalityRepository;
    private final PlatformRoleFunctionalityRepository platformRoleFunctionalityRepository;
    private final PlatformUserFunctionalityOverrideRepository overrideRepository;
    private final RefreshTokenService refreshTokenService;
    private final PasswordEncoder passwordEncoder;

    public List<String> getRoleDefaultFunctionalities(String roleCode) {
        return platformRoleFunctionalityRepository.findByRoleCodeOrderByFunctionalityCodeAsc(roleCode).stream()
                .map(PlatformRoleFunctionalityEntity::getFunctionalityCode)
                .toList();
    }

    /**
     * Computes live Effective Functionalities:
     * (RoleDefaults UNION UserGrants) MINUS UserRevokes
     */
    public List<String> computeEffectiveFunctionalities(UUID platformUserId, String roleCode) {
        Set<String> effective = new LinkedHashSet<>(getRoleDefaultFunctionalities(roleCode));
        List<PlatformUserFunctionalityOverrideEntity> overrides = overrideRepository.findByPlatformUserId(platformUserId);

        for (PlatformUserFunctionalityOverrideEntity ov : overrides) {
            if ("GRANT".equalsIgnoreCase(ov.getOverrideType())) {
                effective.add(ov.getFunctionalityCode());
            }
        }
        for (PlatformUserFunctionalityOverrideEntity ov : overrides) {
            if ("REVOKE".equalsIgnoreCase(ov.getOverrideType())) {
                effective.remove(ov.getFunctionalityCode());
            }
        }
        List<String> sorted = new ArrayList<>(effective);
        Collections.sort(sorted);
        return sorted;
    }

    public PlatformRbacCatalogResponseDto getRbacCatalog() {
        List<PlatformRoleEntity> roles = platformRoleRepository.findAll();
        List<PlatformFunctionalityEntity> functionalities = platformFunctionalityRepository.findAllByOrderBySortOrderAsc();

        List<PlatformRbacCatalogResponseDto.RoleMatrixItemDto> roleDtos = roles.stream()
                .map(r -> PlatformRbacCatalogResponseDto.RoleMatrixItemDto.builder()
                        .roleCode(r.getRoleCode())
                        .displayName(r.getDisplayName())
                        .description(r.getDescription())
                        .defaultFunctionalities(getRoleDefaultFunctionalities(r.getRoleCode()))
                        .build())
                .toList();

        List<PlatformRbacCatalogResponseDto.FunctionalityItemDto> funcDtos = functionalities.stream()
                .map(f -> PlatformRbacCatalogResponseDto.FunctionalityItemDto.builder()
                        .code(f.getCode())
                        .moduleName(f.getModuleName())
                        .displayName(f.getDisplayName())
                        .description(f.getDescription())
                        .build())
                .toList();

        return PlatformRbacCatalogResponseDto.builder()
                .roles(roleDtos)
                .functionalities(funcDtos)
                .build();
    }

    @Transactional(readOnly = true)
    public PagedResponse<PlatformUserSummaryResponseDto> listPlatformUsers(int page, int size) {
        int boundedSize = Math.min(Math.max(size, 1), 100);
        Pageable pageable = PageRequest.of(Math.max(page, 0), boundedSize, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<PlatformUserEntity> userPage = platformUserRepository.findAll(pageable);

        List<PlatformUserSummaryResponseDto> content = userPage.getContent().stream()
                .map(user -> {
                    List<PlatformUserFunctionalityOverrideEntity> overrides = overrideRepository.findByPlatformUserId(user.getId());
                    List<String> effective = computeEffectiveFunctionalities(user.getId(), user.getRoleCode());
                    return PlatformUserSummaryResponseDto.builder()
                            .id(user.getId())
                            .fullName(user.getFullName())
                            .email(user.getEmail())
                            .roleCode(user.getRoleCode())
                            .status(user.getStatus())
                            .effectiveFunctionalityCount(effective.size())
                            .customOverrideCount(overrides.size())
                            .lastLoginAtUtc(user.getLastLoginAt() != null ? user.getLastLoginAt().toString() : null)
                            .createdAtUtc(user.getCreatedAt() != null ? user.getCreatedAt().toString() : null)
                            .build();
                })
                .toList();

        return PagedResponse.of(userPage, content);
    }

    @Transactional(readOnly = true)
    public PlatformUserDetailResponseDto getPlatformUserDetail(UUID userId) {
        PlatformUserEntity user = platformUserRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Platform user not found.", HttpStatus.NOT_FOUND));
        return toDetailDto(user);
    }

    @Transactional
    public PlatformUserDetailResponseDto createPlatformUser(CreatePlatformUserRequestDto request, UUID actorUserId) {
        String normalizedEmail = request.getEmail().trim().toLowerCase();
        if (platformUserRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ApiException("A platform user with this email already exists.", HttpStatus.CONFLICT);
        }

        String roleCode = request.getRoleCode().trim().toUpperCase();
        validateRoleExists(roleCode);
        validateFunctionalitiesExist(request.getGrantedFunctionalities());
        validateFunctionalitiesExist(request.getRevokedFunctionalities());

        PlatformUserEntity user = PlatformUserEntity.builder()
                .id(UUID.randomUUID())
                .email(normalizedEmail)
                .fullName(request.getFullName().trim())
                .phone(request.getPhone() != null ? request.getPhone().trim() : null)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .roleCode(roleCode)
                .status("ACTIVE")
                .build();
        platformUserRepository.save(user);

        saveOverrides(user.getId(), roleCode, request.getGrantedFunctionalities(), request.getRevokedFunctionalities(), actorUserId);

        log.info("Platform user created: id={}, email={}, role={}, createdBy={}",
                user.getId(), user.getEmail(), user.getRoleCode(), actorUserId);
        return toDetailDto(user);
    }

    @Transactional
    public PlatformUserDetailResponseDto updatePlatformUserAccess(
            UUID userId, UpdatePlatformUserAccessRequestDto request, UUID actorUserId) {
        PlatformUserEntity user = platformUserRepository.findById(userId)
                .orElseThrow(() -> new ApiException("Platform user not found.", HttpStatus.NOT_FOUND));

        String newRoleCode = request.getRoleCode().trim().toUpperCase();
        String newStatus = request.getStatus().trim().toUpperCase();
        if (!"ACTIVE".equals(newStatus) && !"SUSPENDED".equals(newStatus)) {
            throw new ApiException("Status must be ACTIVE or SUSPENDED.", HttpStatus.BAD_REQUEST);
        }

        if (user.getId().equals(actorUserId) && "SUSPENDED".equals(newStatus)) {
            throw new ApiException("You cannot suspend your own platform account.", HttpStatus.BAD_REQUEST);
        }

        validateRoleExists(newRoleCode);
        validateFunctionalitiesExist(request.getGrantedFunctionalities());
        validateFunctionalitiesExist(request.getRevokedFunctionalities());

        user.setRoleCode(newRoleCode);
        user.setStatus(newStatus);
        platformUserRepository.save(user);

        overrideRepository.deleteByPlatformUserId(userId);
        overrideRepository.flush();
        saveOverrides(userId, newRoleCode, request.getGrantedFunctionalities(), request.getRevokedFunctionalities(), actorUserId);

        // Immediately invalidate existing refresh tokens so permission/status changes take effect on next refresh
        refreshTokenService.revokeAllSessionsForUser(userId, "PLATFORM");

        log.info("Platform user access updated: id={}, role={}, status={}, updatedBy={}",
                userId, newRoleCode, newStatus, actorUserId);
        return toDetailDto(user);
    }

    private void saveOverrides(
            UUID userId,
            String roleCode,
            List<String> grantedFunctionalities,
            List<String> revokedFunctionalities,
            UUID actorUserId) {
        Set<String> roleDefaults = new LinkedHashSet<>(getRoleDefaultFunctionalities(roleCode));

        if (grantedFunctionalities != null) {
            for (String code : grantedFunctionalities) {
                String normalized = code.trim().toUpperCase();
                if (!roleDefaults.contains(normalized)) {
                    overrideRepository.save(PlatformUserFunctionalityOverrideEntity.builder()
                            .id(UUID.randomUUID())
                            .platformUserId(userId)
                            .functionalityCode(normalized)
                            .overrideType("GRANT")
                            .grantedByUserId(actorUserId)
                            .build());
                }
            }
        }

        if (revokedFunctionalities != null) {
            for (String code : revokedFunctionalities) {
                String normalized = code.trim().toUpperCase();
                if (roleDefaults.contains(normalized)) {
                    overrideRepository.save(PlatformUserFunctionalityOverrideEntity.builder()
                            .id(UUID.randomUUID())
                            .platformUserId(userId)
                            .functionalityCode(normalized)
                            .overrideType("REVOKE")
                            .grantedByUserId(actorUserId)
                            .build());
                }
            }
        }
    }

    private void validateRoleExists(String roleCode) {
        if (!platformRoleRepository.existsById(roleCode)) {
            throw new ApiException("Unknown platform role code: " + roleCode, HttpStatus.BAD_REQUEST);
        }
    }

    private void validateFunctionalitiesExist(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return;
        }
        for (String code : codes) {
            if (code == null || code.isBlank() || !platformFunctionalityRepository.existsById(code.trim().toUpperCase())) {
                throw new ApiException("Unknown platform functionality code: " + code, HttpStatus.BAD_REQUEST);
            }
        }
    }

    private PlatformUserDetailResponseDto toDetailDto(PlatformUserEntity user) {
        List<String> roleDefaults = getRoleDefaultFunctionalities(user.getRoleCode());
        List<PlatformUserFunctionalityOverrideEntity> overrides = overrideRepository.findByPlatformUserId(user.getId());
        List<String> grants = overrides.stream()
                .filter(o -> "GRANT".equalsIgnoreCase(o.getOverrideType()))
                .map(PlatformUserFunctionalityOverrideEntity::getFunctionalityCode)
                .sorted()
                .toList();
        List<String> revokes = overrides.stream()
                .filter(o -> "REVOKE".equalsIgnoreCase(o.getOverrideType()))
                .map(PlatformUserFunctionalityOverrideEntity::getFunctionalityCode)
                .sorted()
                .toList();
        List<String> effective = computeEffectiveFunctionalities(user.getId(), user.getRoleCode());

        return PlatformUserDetailResponseDto.builder()
                .id(user.getId())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .phone(user.getPhone())
                .roleCode(user.getRoleCode())
                .status(user.getStatus())
                .roleDefaultFunctionalities(roleDefaults)
                .grantedFunctionalities(grants)
                .revokedFunctionalities(revokes)
                .effectiveFunctionalities(effective)
                .lastLoginAtUtc(user.getLastLoginAt() != null ? user.getLastLoginAt().toString() : null)
                .createdAtUtc(user.getCreatedAt() != null ? user.getCreatedAt().toString() : null)
                .build();
    }
}
