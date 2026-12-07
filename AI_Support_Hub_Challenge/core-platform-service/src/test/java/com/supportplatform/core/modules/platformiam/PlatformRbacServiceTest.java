package com.supportplatform.core.modules.platformiam;

import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.platformiam.entity.PlatformRoleFunctionalityEntity;
import com.supportplatform.core.modules.platformiam.entity.PlatformUserFunctionalityOverrideEntity;
import com.supportplatform.core.modules.platformiam.repository.PlatformFunctionalityRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformRoleFunctionalityRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformRoleRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserFunctionalityOverrideRepository;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserRepository;
import com.supportplatform.core.modules.platformiam.service.PlatformRbacService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlatformRbacServiceTest {

    @Mock private PlatformUserRepository platformUserRepository;
    @Mock private PlatformRoleRepository platformRoleRepository;
    @Mock private PlatformFunctionalityRepository platformFunctionalityRepository;
    @Mock private PlatformRoleFunctionalityRepository platformRoleFunctionalityRepository;
    @Mock private PlatformUserFunctionalityOverrideRepository overrideRepository;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private PasswordEncoder passwordEncoder;

    @InjectMocks
    private PlatformRbacService rbacService;

    @Test
    void shouldComputeEffectiveFunctionalitiesWithGrantAndRevokeOverrides() {
        UUID userId = UUID.randomUUID();
        when(platformRoleFunctionalityRepository.findByRoleCodeOrderByFunctionalityCodeAsc("PLATFORM_OPERATIONS_ADMIN"))
                .thenReturn(List.of(
                        new PlatformRoleFunctionalityEntity("PLATFORM_OPERATIONS_ADMIN", "TENANT_REGISTRY_VIEW"),
                        new PlatformRoleFunctionalityEntity("PLATFORM_OPERATIONS_ADMIN", "PROVISIONING_SAGA_VIEW"),
                        new PlatformRoleFunctionalityEntity("PLATFORM_OPERATIONS_ADMIN", "PROVISIONING_SAGA_RETRY")
                ));

        when(overrideRepository.findByPlatformUserId(userId)).thenReturn(List.of(
                PlatformUserFunctionalityOverrideEntity.builder()
                        .platformUserId(userId)
                        .functionalityCode("PLAN_CATALOG_MANAGE")
                        .overrideType("GRANT")
                        .build(),
                PlatformUserFunctionalityOverrideEntity.builder()
                        .platformUserId(userId)
                        .functionalityCode("PROVISIONING_SAGA_RETRY")
                        .overrideType("REVOKE")
                        .build()
        ));

        List<String> effective = rbacService.computeEffectiveFunctionalities(userId, "PLATFORM_OPERATIONS_ADMIN");

        assertThat(effective).containsExactlyInAnyOrder(
                "TENANT_REGISTRY_VIEW",
                "PROVISIONING_SAGA_VIEW",
                "PLAN_CATALOG_MANAGE"
        );
        assertThat(effective).doesNotContain("PROVISIONING_SAGA_RETRY");
    }
}
