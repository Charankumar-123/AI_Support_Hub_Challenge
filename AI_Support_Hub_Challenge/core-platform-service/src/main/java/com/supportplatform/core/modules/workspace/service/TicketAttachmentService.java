package com.supportplatform.core.modules.workspace.service;

import com.supportplatform.core.global.config.TenantContextHolder;
import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.global.security.AuthenticatedUserPrincipal;
import com.supportplatform.core.modules.billing.service.TenantUsageAndQuotaService;
import com.supportplatform.core.modules.tenant.repository.OrganizationRepository;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.TicketAttachmentDto;
import com.supportplatform.core.modules.workspace.dto.TicketAndApprovalDtos.UploadAttachmentRequestDto;
import com.supportplatform.core.modules.workspace.entity.TicketAttachmentEntity;
import com.supportplatform.core.modules.workspace.entity.TicketEntity;
import com.supportplatform.core.modules.workspace.repository.TicketAttachmentRepository;
import com.supportplatform.core.modules.workspace.repository.TicketRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Validates and manages ticket attachments (images, screenshots, documents, and audio clips).
 */
@Service
@RequiredArgsConstructor
public class TicketAttachmentService {

    private static final long MAX_ATTACHMENT_BYTES = 2L * 1024L * 1024L; // 2 MB cap per attachment
    private static final Set<String> ALLOWED_PREFIXES = Set.of(
            "image/", "audio/", "text/plain", "text/csv", "application/pdf",
            "application/msword", "application/vnd.openxmlformats-officedocument.");

    private final TicketAttachmentRepository attachmentRepository;
    private final TicketRepository ticketRepository;
    private final TicketHistoryService historyService;
    private final TicketAuditService auditService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private TenantUsageAndQuotaService usageQuotaService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private OrganizationRepository organizationRepository;

    public record AttachmentDownloadData(String fileName, String contentType, byte[] bytes) {}

    @Transactional
    public TicketAttachmentDto uploadAttachment(
            AuthenticatedUserPrincipal actor,
            UUID ticketId,
            UploadAttachmentRequestDto req) {
        TicketEntity ticket = ticketRepository.findById(ticketId)
                .orElseThrow(() -> new ApiException("Ticket not found.", HttpStatus.NOT_FOUND));

        String contentType = req.getContentType().trim().toLowerCase();
        if (ALLOWED_PREFIXES.stream().noneMatch(contentType::startsWith)) {
            throw new ApiException("Unsupported attachment type: " + contentType, HttpStatus.BAD_REQUEST);
        }

        String rawBase64 = stripDataUriPrefix(req.getDataBase64().trim());
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(rawBase64);
        } catch (IllegalArgumentException ex) {
            throw new ApiException("Invalid base64 attachment payload.", HttpStatus.BAD_REQUEST);
        }
        if (decoded.length == 0 || decoded.length > MAX_ATTACHMENT_BYTES) {
            throw new ApiException("Attachment must be between 1 byte and 2 MB.", HttpStatus.BAD_REQUEST);
        }

        String cleanFileName = sanitizeFileName(req.getFileName());
        String mediaKind = resolveMediaKind(contentType, cleanFileName);
        UUID attachmentId = UUID.randomUUID();

        if (usageQuotaService != null && organizationRepository != null) {
            UUID orgId = actor != null && actor.getOrganizationId() != null
                    ? actor.getOrganizationId()
                    : organizationRepository.findByTenantSchema(TenantContextHolder.getTenantSchemaOrDefault())
                            .map(o -> o.getId()).orElse(null);
            if (orgId != null) {
                usageQuotaService.checkAndRecordStorageBytes(orgId, decoded.length);
            }
        }

        TicketAttachmentEntity saved = attachmentRepository.save(TicketAttachmentEntity.builder()
                .id(attachmentId)
                .ticketId(ticket.getId())
                .fileName(cleanFileName)
                .contentType(contentType)
                .mediaKind(mediaKind)
                .fileSizeBytes((long) decoded.length)
                .storageKey("tenant-inline/" + ticket.getId() + "/" + attachmentId)
                .dataBase64(rawBase64)
                .uploadedById(actor != null && actor.getUserId() != null ? actor.getUserId().toString() : "SYSTEM")
                .uploadedByName(actor != null && actor.getFullName() != null ? actor.getFullName() : "Support Staff")
                .build());

        historyService.recordActivity(
                ticket.getId(),
                "ATTACHMENT_ADDED",
                actor,
                "Uploaded " + mediaKind.toLowerCase() + " attachment: " + cleanFileName + " (" + decoded.length + " bytes)",
                "{\"attachmentId\":\"" + attachmentId + "\",\"mediaKind\":\"" + mediaKind + "\"}");
        auditService.record(actor, "TICKET_ATTACHMENT_UPLOADED", ticket.getTicketNumber(), cleanFileName);

        return toDto(saved);
    }

    @Transactional(readOnly = true)
    public List<TicketAttachmentDto> listAttachments(UUID ticketId) {
        return attachmentRepository.findByTicketIdOrderByCreatedAtDesc(ticketId).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public AttachmentDownloadData downloadAttachment(UUID ticketId, UUID attachmentId) {
        TicketAttachmentEntity entity = attachmentRepository.findByIdAndTicketId(attachmentId, ticketId)
                .orElseThrow(() -> new ApiException("Attachment not found.", HttpStatus.NOT_FOUND));
        byte[] bytes = entity.getDataBase64() != null
                ? Base64.getDecoder().decode(entity.getDataBase64())
                : new byte[0];
        return new AttachmentDownloadData(entity.getFileName(), entity.getContentType(), bytes);
    }

    private TicketAttachmentDto toDto(TicketAttachmentEntity e) {
        return TicketAttachmentDto.builder()
                .id(e.getId())
                .ticketId(e.getTicketId())
                .fileName(e.getFileName())
                .contentType(e.getContentType())
                .mediaKind(e.getMediaKind())
                .fileSizeBytes(e.getFileSizeBytes())
                .uploadedByName(e.getUploadedByName())
                .createdAtUtc(e.getCreatedAt() != null ? e.getCreatedAt().toString() : null)
                .build();
    }

    private String stripDataUriPrefix(String b64) {
        int comma = b64.indexOf(',');
        return (b64.startsWith("data:") && comma > 0) ? b64.substring(comma + 1) : b64;
    }

    private String sanitizeFileName(String raw) {
        String name = raw.replace("\\", "/");
        int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        name = name.replaceAll("[^a-zA-Z0-9._-]", "_");
        return name.isBlank() ? "attachment.bin" : (name.length() > 180 ? name.substring(0, 180) : name);
    }

    private String resolveMediaKind(String contentType, String fileName) {
        if (contentType.startsWith("image/")) {
            return fileName.toLowerCase().contains("screen") ? "SCREENSHOT" : "IMAGE";
        }
        if (contentType.startsWith("audio/")) {
            return "AUDIO";
        }
        return "DOCUMENT";
    }
}
