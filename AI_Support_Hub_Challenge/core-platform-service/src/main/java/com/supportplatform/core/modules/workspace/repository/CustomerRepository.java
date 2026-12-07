package com.supportplatform.core.modules.workspace.repository;

import com.supportplatform.core.modules.workspace.entity.CustomerEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface CustomerRepository extends JpaRepository<CustomerEntity, UUID> {
}
