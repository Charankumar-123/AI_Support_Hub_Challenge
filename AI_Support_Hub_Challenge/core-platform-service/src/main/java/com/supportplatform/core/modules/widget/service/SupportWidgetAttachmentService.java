package com.supportplatform.core.modules.widget.service;

import com.supportplatform.core.global.exception.ApiException;
import com.supportplatform.core.modules.widget.dto.SupportWidgetDtos.WidgetAttachmentDto;
import com.supportplatform.core.modules.widget.entity.ConversationAttachmentEntity;
import com.supportplatform.core.modules.widget.repository.ConversationAttachmentRepository;
import com.supportplatform.core.modules.workspace.entity.ConversationEntity;
import com.supportplatform.core.modules.workspace.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Handles tenant-isolated file and image attachments uploaded via the Customer Web Chat Widget.
 */
@Service
@RequiredArgsConstructor
public class SupportWidgetAttachmentService {

    private static final long MAX_FILE_BYTES = 10L * 1024L * 1024L;
    private static final Set<String> ALLOWED_PREFIXES = Set.of(
            "image/",
            "application/pdf",
            "text/",
            "application/json",
            "application/msword",
            "application/vnd.openxmlformats-officedocument."
    );

    private final ConversationAttachmentRepository attachmentRepository;
    private final ConversationRepository conversationRepository;

    public record LoadedWidgetAttachment(
            String originalFilename,
            String contentType,
            boolean image,
            byte[] bytes
    ) {}

    @Transactional
    public WidgetAttachmentDto uploadAttachment(UUID conversationId, UUID customerId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException("Uploaded file cannot be empty.", HttpStatus.BAD_REQUEST);
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ApiException("File exceeds maximum allowed size of 10 MB.", HttpStatus.BAD_REQUEST);
        }

        ConversationEntity conv = conversationRepository.findByIdAndCustomerId(conversationId, customerId)
                .orElseThrow(() -> new ApiException("Conversation not found.", HttpStatus.NOT_FOUND));

        String rawContentType = file.getContentType() != null
                ? file.getContentType().trim().toLowerCase()
                : "application/octet-stream";
        if (ALLOWED_PREFIXES.stream().noneMatch(rawContentType::startsWith)) {
            throw new ApiException("Unsupported file type: " + rawContentType, HttpStatus.BAD_REQUEST);
        }

        String sanitizedFilename = sanitizeFilename(file.getOriginalFilename());
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ApiException("Could not read uploaded file.", HttpStatus.BAD_REQUEST);
        }

        UUID attachmentId = UUID.randomUUID();
        boolean isImage = rawContentType.startsWith("image/");
        ConversationAttachmentEntity saved = attachmentRepository.save(ConversationAttachmentEntity.builder()
                .id(attachmentId)
                .conversationId(conv.getId())
                .customerId(customerId)
                .originalFilename(sanitizedFilename)
                .contentType(rawContentType)
                .fileSize((long) bytes.length)
                .isImage(isImage)
                .dataBase64(Base64.getEncoder().encodeToString(bytes))
                .build());

        return toDto(saved);
    }

    @Transactional
    public List<ConversationAttachmentEntity> linkAttachmentsToMessage(
            UUID conversationId,
            UUID customerId,
            List<UUID> attachmentIds,
            UUID messageId) {
        if (attachmentIds == null || attachmentIds.isEmpty()) {
            return List.of();
        }
        List<ConversationAttachmentEntity> entities = attachmentRepository
                .findByIdInAndConversationIdAndCustomerId(attachmentIds, conversationId, customerId);
        for (ConversationAttachmentEntity entity : entities) {
            if (entity.getMessageId() == null) {
                entity.setMessageId(messageId);
            }
        }
        return attachmentRepository.saveAll(entities);
    }

    @Transactional(readOnly = true)
    public LoadedWidgetAttachment loadAttachment(UUID customerId, UUID attachmentId) {
        ConversationAttachmentEntity entity = attachmentRepository.findById(attachmentId)
                .filter(att -> att.getCustomerId().equals(customerId))
                .orElseThrow(() -> new ApiException("Attachment not found.", HttpStatus.NOT_FOUND));

        byte[] bytes = Base64.getDecoder().decode(entity.getDataBase64());
        return new LoadedWidgetAttachment(
                entity.getOriginalFilename(),
                entity.getContentType(),
                Boolean.TRUE.equals(entity.getIsImage()),
                bytes
        );
    }

    public WidgetAttachmentDto toDto(ConversationAttachmentEntity entity) {
        return WidgetAttachmentDto.builder()
                .id(entity.getId())
                .conversationId(entity.getConversationId())
                .messageId(entity.getMessageId())
                .originalFilename(entity.getOriginalFilename())
                .contentType(entity.getContentType())
                .fileSize(entity.getFileSize())
                .image(Boolean.TRUE.equals(entity.getIsImage()))
                .url("/api/v1/attachments/" + entity.getId())
                .createdAt(entity.getCreatedAt() != null ? entity.getCreatedAt().toString() : null)
                .build();
    }

    private String sanitizeFilename(String raw) {
        if (raw == null || raw.isBlank()) {
            return "attachment.bin";
        }
        String clean = raw.replace("\\", "/");
        int slash = clean.lastIndexOf('/');
        if (slash >= 0) {
            clean = clean.substring(slash + 1);
        }
        clean = clean.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (clean.isBlank()) {
            return "attachment.bin";
        }
        return clean.length() > 180 ? clean.substring(0, 180) : clean;
    }
}
