package edu.ehr.web;

import edu.ehr.domain.MedicalAttachment;
import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.service.AccessService;
import edu.ehr.service.AuditService;
import edu.ehr.service.MedicalAttachmentService;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
@RequestMapping("/api/patients/{patientId}/records/{recordId}/attachments")
public class MedicalAttachmentController {
    public record AttachmentView(long id, String fileName, String contentType, long sizeBytes,
                                 Instant createdAt, String downloadUrl) { }

    private final MedicalAttachmentService attachments;
    private final UserAccountRepository users;
    private final AccessService access;
    private final AuditService audit;

    public MedicalAttachmentController(MedicalAttachmentService attachments, UserAccountRepository users,
                                       AccessService access, AuditService audit) {
        this.attachments = attachments;
        this.users = users;
        this.access = access;
        this.audit = audit;
    }

    @GetMapping
    public List<AttachmentView> list(@PathVariable Long patientId, @PathVariable Long recordId,
                                    Authentication authentication) {
        UserAccount actor = authorize(patientId, authentication, false);
        List<AttachmentView> result = attachments.list(recordId, patientId).stream()
                .map(item -> view(item, patientId, recordId)).toList();
        audit.record(actor.getId(), patientId, "ATTACHMENTS_LISTED", null);
        return result;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public AttachmentView upload(@PathVariable Long patientId, @PathVariable Long recordId,
                                 @RequestPart("file") @NotNull MultipartFile file,
                                 Authentication authentication) {
        UserAccount actor = authorize(patientId, authentication, true);
        MedicalAttachment saved = attachments.upload(recordId, patientId, actor.getId(), file);
        audit.record(actor.getId(), patientId, "RECORD_ATTACHMENT_UPLOADED", null);
        return view(saved, patientId, recordId);
    }

    @GetMapping("/{attachmentId}")
    public ResponseEntity<byte[]> download(@PathVariable Long patientId, @PathVariable Long recordId,
                                           @PathVariable Long attachmentId,
                                           Authentication authentication) {
        UserAccount actor = authorize(patientId, authentication, false);
        MedicalAttachment attachment = attachments.find(recordId, patientId, attachmentId);
        byte[] content = attachments.read(recordId, patientId, attachmentId);
        audit.record(actor.getId(), patientId, "RECORD_ATTACHMENT_DOWNLOADED", null);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(attachment.getContentType()))
                .contentLength(content.length)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(attachment.getOriginalName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(content);
    }

    @DeleteMapping("/{attachmentId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long patientId, @PathVariable Long recordId,
                       @PathVariable Long attachmentId,
                       Authentication authentication) {
        UserAccount actor = authorize(patientId, authentication, true);
        attachments.delete(recordId, patientId, attachmentId);
        audit.record(actor.getId(), patientId, "RECORD_ATTACHMENT_DELETED", null);
    }

    private UserAccount authorize(Long patientId, Authentication authentication, boolean write) {
        Long actorId = Long.valueOf(authentication.getName());
        UserAccount actor = users.findById(actorId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Account required"));
        if (actor.getRole() == Role.ADMIN && actor.isVerified()) return actor;
        if (actor.getRole() == Role.PATIENT && actorId.equals(patientId) && !write) return actor;
        if (actor.getRole() == Role.DOCTOR && actor.isVerified()) {
            access.requireActive(patientId, actorId);
            return actor;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                write ? "Only authorized doctors and administrators may change attachments"
                        : "You may only view your own attachments");
    }

    private AttachmentView view(MedicalAttachment attachment, Long patientId, Long recordId) {
        return new AttachmentView(attachment.getId(), attachment.getOriginalName(),
                attachment.getContentType(), attachment.getSizeBytes(), attachment.getCreatedAt(),
                "/api/patients/" + patientId + "/records/" + recordId
                        + "/attachments/" + attachment.getId());
    }
}
