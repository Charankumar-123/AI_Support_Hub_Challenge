package com.supportplatform.ai.modules.studio;

import com.supportplatform.ai.global.security.TenantJwtPrincipal;
import com.supportplatform.ai.modules.studio.AiStudioDtos.CreateKnowledgeDocRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.CreateToolRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.PublishAiConfigVersionRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.UpdateDocumentStatusRequestDto;
import com.supportplatform.ai.modules.studio.AiStudioDtos.UpdateToolPolicyRequestDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AiStudioController {

    private final AiStudioService studioService;

    @GetMapping("/ai/agents")
    @PreAuthorize("hasAuthority('FUNC_AI_CONFIG_VIEW')")
    public ResponseEntity<Map<String, Object>> listAiAgents(@AuthenticationPrincipal TenantJwtPrincipal principal) {
        return ResponseEntity.ok(AiStudioDtos.ok("AI agents loaded.", 200, studioService.listAiAgents(principal)));
    }

    @PostMapping("/ai/agents/{agentId}/versions")
    @PreAuthorize("hasAuthority('FUNC_AI_CONFIG_MANAGE')")
    public ResponseEntity<Map<String, Object>> publishVersion(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID agentId,
            @Valid @RequestBody PublishAiConfigVersionRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AiStudioDtos.ok("Published new AI configuration version.", 201,
                        studioService.publishNewConfigVersion(principal, agentId, req)));
    }

    @PostMapping("/ai/agents/{agentId}/rollback/{versionNumber}")
    @PreAuthorize("hasAuthority('FUNC_AI_CONFIG_MANAGE')")
    public ResponseEntity<Map<String, Object>> rollbackVersion(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID agentId,
            @PathVariable int versionNumber) {
        return ResponseEntity.ok(AiStudioDtos.ok("Rolled back AI configuration to v" + versionNumber + ".", 200,
                studioService.rollbackConfigVersion(principal, agentId, versionNumber)));
    }

    @GetMapping("/knowledge/documents")
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_VIEW')")
    public ResponseEntity<Map<String, Object>> listDocuments(@AuthenticationPrincipal TenantJwtPrincipal principal) {
        return ResponseEntity.ok(AiStudioDtos.ok("Knowledge documents loaded.", 200, studioService.listDocuments(principal)));
    }

    @GetMapping("/knowledge/documents/{docId}/chunks")
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_VIEW')")
    public ResponseEntity<Map<String, Object>> listChunks(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID docId) {
        return ResponseEntity.ok(AiStudioDtos.ok("Knowledge chunks loaded.", 200, studioService.listDocumentChunks(principal, docId)));
    }

    @PostMapping("/knowledge/documents")
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_MANAGE')")
    public ResponseEntity<Map<String, Object>> createDocument(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @Valid @RequestBody CreateKnowledgeDocRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AiStudioDtos.ok("Knowledge document indexed & published.", 201, studioService.createDocument(principal, req)));
    }

    @PostMapping(value = "/knowledge/documents/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_MANAGE')")
    public ResponseEntity<Map<String, Object>> uploadDocument(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "sourceType", required = false) String sourceType,
            @RequestParam(value = "visibilityScope", required = false) String visibilityScope) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AiStudioDtos.ok("Document parsed, chunked, embedded & published.", 201,
                        studioService.uploadDocumentFile(principal, file, title, sourceType, visibilityScope, null)));
    }

    @GetMapping("/knowledge/documents/{docId}/versions")
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_VIEW')")
    public ResponseEntity<Map<String, Object>> listDocumentVersions(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID docId) {
        return ResponseEntity.ok(AiStudioDtos.ok("Knowledge document versions loaded.", 200,
                studioService.listDocumentVersions(principal, docId)));
    }

    @PostMapping("/knowledge/documents/{docId}/versions")
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_MANAGE')")
    public ResponseEntity<Map<String, Object>> publishDocumentNewVersion(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID docId,
            @Valid @RequestBody CreateKnowledgeDocRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AiStudioDtos.ok("New knowledge document version published.", 201,
                        studioService.publishDocumentNewVersion(principal, docId, req, null)));
    }

    @PostMapping(value = "/knowledge/documents/{docId}/upload-version", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_MANAGE')")
    public ResponseEntity<Map<String, Object>> uploadDocumentNewVersion(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID docId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "title", required = false) String title,
            @RequestParam(value = "sourceType", required = false) String sourceType,
            @RequestParam(value = "visibilityScope", required = false) String visibilityScope) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AiStudioDtos.ok("Uploaded file as new knowledge document version.", 201,
                        studioService.uploadDocumentFile(principal, file, title, sourceType, visibilityScope, docId)));
    }

    @PostMapping("/knowledge/documents/{docId}/rollback/{versionNumber}")
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_MANAGE')")
    public ResponseEntity<Map<String, Object>> rollbackDocumentVersion(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID docId,
            @PathVariable int versionNumber) {
        return ResponseEntity.ok(AiStudioDtos.ok("Rolled back knowledge document to v" + versionNumber + ".", 200,
                studioService.rollbackDocumentVersion(principal, docId, versionNumber)));
    }

    @PatchMapping("/knowledge/documents/{docId}/status")
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_MANAGE')")
    public ResponseEntity<Map<String, Object>> updateDocStatus(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID docId,
            @Valid @RequestBody UpdateDocumentStatusRequestDto body) {
        return ResponseEntity.ok(AiStudioDtos.ok("Knowledge document status updated.", 200,
                studioService.updateDocumentStatus(principal, docId, body.getStatus())));
    }

    @PostMapping("/knowledge/reindex")
    @PreAuthorize("hasAuthority('FUNC_KB_DOCUMENT_MANAGE')")
    public ResponseEntity<Map<String, Object>> reindexKnowledgeBase(
            @AuthenticationPrincipal TenantJwtPrincipal principal) {
        return ResponseEntity.ok(AiStudioDtos.ok("Knowledge base semantic embeddings re-indexed.", 200,
                studioService.reindexKnowledgeBase(principal)));
    }

    @GetMapping("/tools/catalog")
    @PreAuthorize("hasAuthority('FUNC_AI_CONFIG_VIEW') or hasAuthority('FUNC_TOOL_POLICY_MANAGE')")
    public ResponseEntity<Map<String, Object>> listTools(@AuthenticationPrincipal TenantJwtPrincipal principal) {
        return ResponseEntity.ok(AiStudioDtos.ok("Organization tools loaded.", 200, studioService.listTools(principal)));
    }

    @PostMapping("/tools/catalog")
    @PreAuthorize("hasAuthority('FUNC_TOOL_POLICY_MANAGE')")
    public ResponseEntity<Map<String, Object>> createTool(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @Valid @RequestBody CreateToolRequestDto req) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AiStudioDtos.ok("Organization tool registered.", 201, studioService.createTool(principal, req)));
    }

    @PatchMapping("/tools/catalog/{toolId}")
    @PreAuthorize("hasAuthority('FUNC_TOOL_POLICY_MANAGE')")
    public ResponseEntity<Map<String, Object>> updateToolPolicy(
            @AuthenticationPrincipal TenantJwtPrincipal principal,
            @PathVariable UUID toolId,
            @Valid @RequestBody UpdateToolPolicyRequestDto req) {
        return ResponseEntity.ok(AiStudioDtos.ok("Tool policy updated.", 200,
                studioService.updateToolPolicy(principal, toolId, req)));
    }

    @GetMapping("/tools/executions")
    @PreAuthorize("hasAuthority('FUNC_AI_CONFIG_VIEW') or hasAuthority('FUNC_TOOL_POLICY_MANAGE')")
    public ResponseEntity<Map<String, Object>> listToolExecutions(@AuthenticationPrincipal TenantJwtPrincipal principal) {
        return ResponseEntity.ok(AiStudioDtos.ok("Tool executions loaded.", 200, studioService.listToolExecutions(principal)));
    }
}
