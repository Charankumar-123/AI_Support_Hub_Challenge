package com.supportplatform.core.modules.platformiam.service;

import com.supportplatform.core.modules.platformiam.entity.PlatformUserEntity;
import com.supportplatform.core.modules.platformiam.repository.PlatformUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Ensures a bootstrap PLATFORM_SUPER_ADMIN exists on first boot (runs after V1/V2 migrations).
 */
@Component
@Order(2)
@Slf4j
@RequiredArgsConstructor
public class PlatformSuperAdminBootstrapRunner implements ApplicationRunner {

    private final PlatformUserRepository platformUserRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${platform.bootstrap.super-admin.email:superadmin@edesk.io}")
    private String superAdminEmail;

    @Value("${platform.bootstrap.super-admin.password:SuperAdmin#2026}")
    private String superAdminPassword;

    @Value("${platform.bootstrap.super-admin.full-name:Platform Super Admin}")
    private String superAdminFullName;

    @Override
    public void run(ApplicationArguments args) {
        if (!platformUserRepository.existsByRoleCode("PLATFORM_SUPER_ADMIN")) {
            PlatformUserEntity superAdmin = PlatformUserEntity.builder()
                    .id(UUID.randomUUID())
                    .email(superAdminEmail.trim().toLowerCase())
                    .fullName(superAdminFullName)
                    .phone("+919000000000")
                    .passwordHash(passwordEncoder.encode(superAdminPassword))
                    .roleCode("PLATFORM_SUPER_ADMIN")
                    .status("ACTIVE")
                    .build();
            platformUserRepository.save(superAdmin);
            log.info("Bootstrapped initial PLATFORM_SUPER_ADMIN account: email={}", superAdmin.getEmail());
        }
    }
}
