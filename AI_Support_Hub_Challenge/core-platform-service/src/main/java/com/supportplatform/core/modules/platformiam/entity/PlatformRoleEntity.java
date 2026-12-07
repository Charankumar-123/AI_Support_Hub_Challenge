package com.supportplatform.core.modules.platformiam.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "platform_roles", schema = "public")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformRoleEntity {

    @Id
    @Column(name = "role_code", length = 48)
    private String roleCode;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "description", nullable = false, length = 300)
    private String description;

    @Column(name = "is_system_role", nullable = false)
    private Boolean isSystemRole;
}
