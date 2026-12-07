package com.supportplatform.core.modules.platformiam.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

@Entity
@Table(name = "platform_role_functionalities", schema = "public")
@IdClass(PlatformRoleFunctionalityEntity.PlatformRoleFuncId.class)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlatformRoleFunctionalityEntity {

    @Id
    @Column(name = "role_code", length = 48)
    private String roleCode;

    @Id
    @Column(name = "functionality_code", length = 64)
    private String functionalityCode;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PlatformRoleFuncId implements Serializable {
        private String roleCode;
        private String functionalityCode;
    }
}
