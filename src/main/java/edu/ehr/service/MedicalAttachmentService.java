package edu.ehr.service;

import edu.ehr.domain.MedicalAttachment;
import edu.ehr.domain.MedicalRecord;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.MedicalAttachmentRepository;
import edu.ehr.repo.MedicalRecordRepository;
import edu.ehr.repo.UserAccountRepository;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MedicalAttachmentService {
    public static final long MAX_FILE_SIZE = 3L * 1024 * 1024;
    private final MedicalAttachmentRepository attachments;
    private final MedicalRecordRepository records;
    private final UserAccountRepository users;
    private final RecordStorage storage;

    public MedicalAttachmentService(MedicalAttachmentRepository attachments,
                                    MedicalRecordRepository records,
                                    UserAccountRepository users,
                                    RecordStorage storage) {
        this.attachments = attachments;
        this.records = records;
        this.users = users;
        this.storage = storage;
    }

    @Transactional(readOnly = true)
    public List<MedicalAttachment> list(Long recordId, Long patientId) {
        requireRecord(recordId, patientId);
        return attachments.findByRecord_IdOrderByCreatedAtDesc(recordId);
    }

    @Transactional
    public MedicalAttachment upload(Long recordId, Long patientId, Long actorId, MultipartFile file) {
        MedicalRecord record = requireRecord(recordId, patientId);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a PDF, JPEG, or PNG file");
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Each attachment is limited to 3 MB");
        }
        String originalName = safeFileName(file.getOriginalFilename());
        String extension = extension(originalName);
        String expectedType = switch (extension) {
            case "pdf" -> "application/pdf";
            case "jpg", "jpeg" -> "image/jpeg";
            case "png" -> "image/png";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Only PDF, JPEG, and PNG attachments are allowed");
        };
        if (!expectedType.equalsIgnoreCase(file.getContentType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The file extension and declared content type do not match");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read the uploaded attachment", exception);
        }
        if (!hasValidSignature(extension, content)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file content does not match its format");
        }

        UserAccount actor = users.findById(actorId).orElseThrow();
        String storageKey = UUID.randomUUID().toString();
        storage.store(storageKey, content);
        try {
            return attachments.save(new MedicalAttachment(record, actor, storageKey, originalName,
                    expectedType, content.length));
        } catch (RuntimeException exception) {
            storage.delete(storageKey);
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public MedicalAttachment find(Long recordId, Long patientId, Long attachmentId) {
        requireRecord(recordId, patientId);
        return attachments.findById(attachmentId)
                .filter(item -> item.getRecord().getId().equals(recordId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Attachment not found"));
    }

    @Transactional(readOnly = true)
    public byte[] read(Long recordId, Long patientId, Long attachmentId) {
        return storage.read(find(recordId, patientId, attachmentId).getStorageKey());
    }

    @Transactional
    public void delete(Long recordId, Long patientId, Long attachmentId) {
        MedicalAttachment attachment = find(recordId, patientId, attachmentId);
        storage.delete(attachment.getStorageKey());
        attachments.delete(attachment);
    }

    private MedicalRecord requireRecord(Long recordId, Long patientId) {
        return records.findById(recordId)
                .filter(record -> record.getPatient().getId().equals(patientId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Record not found"));
    }

    private String safeFileName(String input) {
        if (input == null || input.isBlank() || input.contains("/") || input.contains("\\")
                || input.codePoints().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid attachment filename");
        }
        String safe = input.trim().replaceAll("[^A-Za-z0-9._ -]", "_");
        if (safe.length() > 180) safe = safe.substring(safe.length() - 180);
        if (safe.isBlank() || safe.startsWith(".")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid attachment filename");
        }
        return safe;
    }

    private String extension(String filename) {
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private boolean hasValidSignature(String extension, byte[] bytes) {
        return switch (extension) {
            case "pdf" -> bytes.length >= 5 && bytes[0] == '%'
                    && bytes[1] == 'P' && bytes[2] == 'D' && bytes[3] == 'F' && bytes[4] == '-';
            case "png" -> bytes.length >= 8 && (bytes[0] & 0xff) == 0x89 && bytes[1] == 'P'
                    && bytes[2] == 'N' && bytes[3] == 'G' && (bytes[4] & 0xff) == 0x0d
                    && (bytes[5] & 0xff) == 0x0a && (bytes[6] & 0xff) == 0x1a && (bytes[7] & 0xff) == 0x0a;
            case "jpg", "jpeg" -> bytes.length >= 3 && (bytes[0] & 0xff) == 0xff
                    && (bytes[1] & 0xff) == 0xd8 && (bytes[2] & 0xff) == 0xff;
            default -> false;
        };
    }
}
