package com.supportplatform.integration.modules.studio;

import com.supportplatform.integration.global.multitenancy.TenantContextHolder;
import com.supportplatform.integration.modules.studio.RestToolExecutionService.ExecuteRestToolRequest;
import com.supportplatform.integration.modules.studio.RestToolExecutionService.ExecuteRestToolResult;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * Internal-only endpoint allowing core-platform-service / ai-rag-policy-service to execute
 * tenant-configured REST tool mappings against external client backends.
 */
@RestController
@RequestMapping("/api/v1/integrations/internal")
@RequiredArgsConstructor
public class IntegrationInternalController {

    private final RestToolExecutionService restToolExecutionService;

    @Value("${platform.security.gateway-shared-secret:edesk-internal-gateway-zero-trust-token-2026}")
    private String internalSharedSecret;

    @PostMapping("/execute")
    public ResponseEntity<Map<String, Object>> executeRestTool(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String secret,
            @RequestHeader(value = "X-Tenant-Schema") String tenantSchema,
            @RequestBody ExecuteRestToolRequest request) {
        verifySecret(secret);
        try {
            TenantContextHolder.setTenantSchema(tenantSchema);
            ExecuteRestToolResult result = restToolExecutionService.executeConfiguredTool(request);
            return ResponseEntity.ok(IntegrationStudioDtos.ok("REST tool execution completed.", 200, result));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @PostMapping("/seed-ecommerce")
    public ResponseEntity<Map<String, Object>> seedEcommerceIntegration(
            @RequestHeader(value = "X-Internal-Gateway-Secret", required = false) String secret,
            @RequestHeader(value = "X-Tenant-Schema") String tenantSchema,
            @RequestParam(value = "orgName", required = false, defaultValue = "ModernStore E-Commerce") String orgName) {
        verifySecret(secret);
        try {
            TenantContextHolder.setTenantSchema(tenantSchema);
            int inserted = restToolExecutionService.seedDefaultEcommerceRestIntegration(tenantSchema, orgName);
            return ResponseEntity.ok(IntegrationStudioDtos.ok("E-commerce REST mappings verified.", 200,
                    Map.of("seededMappings", inserted)));
        } finally {
            TenantContextHolder.clear();
        }
    }

    private void verifySecret(String secret) {
        if (secret == null || !secret.equals(internalSharedSecret)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Unauthorized internal integration call.");
        }
    }
}
