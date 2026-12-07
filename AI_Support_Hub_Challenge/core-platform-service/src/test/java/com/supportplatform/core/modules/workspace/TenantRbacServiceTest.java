package com.supportplatform.core.modules.workspace;

import com.supportplatform.core.modules.billing.repository.SubscriptionRepository;
import com.supportplatform.core.modules.iam.service.RefreshTokenService;
import com.supportplatform.core.modules.workspace.entity.TenantRoleFunctionalityEntity;
import com.supportplatform.core.modules.workspace.entity.TenantUserFunctionalityOverrideEntity;
import com.supportplatform.core.modules.workspace.repository.DepartmentRepository;
import com.supportplatform.core.modules.workspace.repository.TenantAuditLogRepository;
import com.supportplatform.core.modules.workspace.repository.TenantFunctionalityRepository;
import com.supportplatform.core.modules.workspace.repository.TenantRoleFunctionalityRepository;
import com.supportplatform.core.modules.workspace.repository.TenantRoleRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserFunctionalityOverrideRepository;
import com.supportplatform.core.modules.workspace.repository.TenantUserRepository;
import com.supportplatform.core.modules.workspace.repository.UserDepartmentAssignmentRepository;
import com.supportplatform.core.modules.workspace.service.TenantRbacService;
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
class TenantRbacServiceTest {

    @Mock private TenantRoleRepository roleRepository;
    @Mock private TenantFunctionalityRepository functionalityRepository;
    @Mock private TenantRoleFunctionalityRepository roleFunctionalityRepository;
    @Mock private TenantUserRepository userRepository;
    @Mock private TenantUserFunctionalityOverrideRepository overrideRepository;
    @Mock private UserDepartmentAssignmentRepository deptAssignmentRepository;
    @Mock private DepartmentRepository departmentRepository;
    @Mock private TenantAuditLogRepository auditLogRepository;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private RefreshTokenService refreshTokenService;

    @InjectMocks
    private TenantRbacService tenantRbacService;

    @Test
    void shouldComputeEffectiveTenantFunctionalitiesWithGrantsAndRevokes() {
        UUID userId = UUID.randomUUID();
        when(roleFunctionalityRepository.findByRoleCodeOrderByFunctionalityCodeAsc("SUPPORT_MANAGER"))
                .thenReturn(List.of(
                        new TenantRoleFunctionalityEntity("SUPPORT_MANAGER", "ORG_OVERVIEW_VIEW"),
                        new TenantRoleFunctionalityEntity("SUPPORT_MANAGER", "DEPT_TEAM_MANAGE"),
                        new TenantRoleFunctionalityEntity("SUPPORT_MANAGER", "SLA_POLICY_MANAGE")
                ));

        when(overrideRepository.findByUserId(userId)).thenReturn(List.of(
                TenantUserFunctionalityOverrideEntity.builder()
                        .userId(userId)
                        .functionalityCode("KB_DOCUMENT_MANAGE")
                        .overrideType("GRANT")
                        .build(),
                TenantUserFunctionalityOverrideEntity.builder()
                        .userId(userId)
                        .functionalityCode("SLA_POLICY_MANAGE")
                        .overrideType("REVOKE")
                        .build()
        ));

        List<String> effective = tenantRbacService.computeEffectiveFunctionalities(userId, "SUPPORT_MANAGER");

        assertThat(effective).containsExactlyInAnyOrder(
                "ORG_OVERVIEW_VIEW",
                "DEPT_TEAM_MANAGE",
                "KB_DOCUMENT_MANAGE"
        );
        assertThat(effective).doesNotContain("SLA_POLICY_MANAGE");
    }
}
