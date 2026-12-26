package com.supportplatform.ai.modules.studio.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * Extracts normalized plain text from uploaded Knowledge Base documents (.pdf, .docx, .txt, .md, .csv)
 * with explicit size and file-type validation.
 */
@Service
public class DocumentTextExtractorService {

    public static final long MAX_UPLOAD_BYTES = 15L * 1024L * 1024L;
    private static final Set<String> TEXT_EXTENSIONS = Set.of("txt", "md", "markdown", "csv", "json");

    public record ExtractedDocument(String originalFilename, String inferredTitle, String extractedText, String fileExtension) {}

    public ExtractedDocument extract(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded file cannot be empty.");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded file exceeds 15 MB limit.");
        }
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename().trim() : "document.txt";
        String ext = extractExtension(filename);

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unable to read uploaded file bytes.");
        }

        String rawText = extractFromBytes(bytes, ext, file.getContentType());
        String normalized = normalizeWhitespace(rawText);
        if (normalized.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "No extractable text found in '" + filename + "'. Please ensure it is not password-protected or scanned-only.");
        }

        String baseTitle = filename.contains(".")
                ? filename.substring(0, filename.lastIndexOf('.'))
                : filename;
        baseTitle = baseTitle.replace('_', ' ').replace('-', ' ').trim();
        if (baseTitle.isBlank()) {
            baseTitle = "Knowledge Document";
        }
        return new ExtractedDocument(filename, baseTitle, normalized, ext);
    }

    public String extractFromBytes(byte[] bytes, String fileExtension, String contentType) {
        String ext = fileExtension != null ? fileExtension.toLowerCase(Locale.ROOT) : "";
        String mime = contentType != null ? contentType.toLowerCase(Locale.ROOT) : "";

        if ("pdf".equals(ext) || mime.contains("pdf")) {
            return extractPdfText(bytes);
        }
        if ("docx".equals(ext) || mime.contains("wordprocessingml")) {
            return extractDocxText(bytes);
        }
        if (TEXT_EXTENSIONS.contains(ext) || mime.startsWith("text/")) {
            return new String(bytes, StandardCharsets.UTF_8);
        }
        throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                "Unsupported knowledge file format '" + (ext.isBlank() ? mime : ext)
                        + "'. Supported formats: PDF, DOCX, TXT, MD, CSV.");
    }

    private String extractPdfText(byte[] bytes) {
        try (PDDocument doc = PDDocument.load(bytes)) {
            if (doc.isEncrypted()) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST, "Encrypted PDF files are not supported.");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(doc);
        } catch (ResponseStatusException rse) {
            throw rse;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid PDF file: " + ex.getMessage());
        }
    }

    private String extractDocxText(byte[] bytes) {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes));
             XWPFWordExtractor extractor = new XWPFWordExtractor(doc)) {
            return extractor.getText();
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid DOCX file: " + ex.getMessage());
        }
    }

    private String extractExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT).trim();
    }

    private String normalizeWhitespace(String raw) {
        if (raw == null) return "";
        return raw.replace("\r\n", "\n")
                .replace("\r", "\n")
                .replaceAll("\u0000", "")
                .replaceAll("\n{3,}", "\n\n")
                .trim();
    }
}
