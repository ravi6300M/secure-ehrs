package edu.ehr.web;

import edu.ehr.domain.MedicalRecord;
import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.UserAccountRepository;
import edu.ehr.service.AccessService;
import edu.ehr.service.AuditService;
import edu.ehr.service.EhrService;
import edu.ehr.service.LedgerService;
import edu.ehr.service.RecordStorage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.math.BigDecimal;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class EhrController {
    public record CreateRecordRequest(@NotBlank @Size(max = 120) String title,
                                      @NotBlank String content,
                                      @Size(max = 160) String disease,
                                      @Size(max = 1000) String treatmentPlan,
                                      @Size(max = 2000) String medicineUsed,
                                      @Size(max = 2) String encounterType,
                                      @jakarta.validation.constraints.Min(0)
                                      @jakarta.validation.constraints.Max(3650) Integer treatmentDays,
                                      @Size(max = 80) String billNumber,
                                      @jakarta.validation.constraints.DecimalMin("0.00")
                                      @jakarta.validation.constraints.Digits(integer = 10, fraction = 2)
                                      BigDecimal billAmount,
                                      @Size(max = 32) String recordType) { }
    public record GrantResponse(long id, long doctorId, String doctorEmail,
                                String source, Instant expiresAt, Instant revokedAt) { }
    public record RecordSummary(long id, long patientId, String title, String contentHash, Instant createdAt,
                                String disease, String treatmentPlan, String medicineUsed,
                                String patientName, Integer patientAge,
                                String patientMobile, String patientNationalId, String recordType, String encounterType,
                                Integer treatmentDays, String billNumber, BigDecimal billAmount) { }
    public record RecordResponse(long id, long patientId, String title, String content, String contentHash,
                                 Instant createdAt, String disease, String treatmentPlan, String medicineUsed,
                                 String patientName,
                                 Integer patientAge, String patientMobile, String patientNationalId, String recordType,
                                 String encounterType, Integer treatmentDays, String billNumber,
                                 BigDecimal billAmount) { }
    public record AccessLogResponse(Instant createdAt, String action, String outcome,
                                    String actorEmail, String eventHash) { }

    private final EhrService ehr;
    private final AccessService access;
    private final UserAccountRepository users;
    private final LedgerService ledger;
    private final AuditService audit;
    private final RecordStorage storage;

    public EhrController(EhrService ehr, AccessService access, UserAccountRepository users,
                         LedgerService ledger, AuditService audit, RecordStorage storage) {
        this.ehr = ehr;
        this.access = access;
        this.users = users;
        this.ledger = ledger;
        this.audit = audit;
        this.storage = storage;
    }

    @PostMapping("/patients/{patientId}/records")
    @ResponseStatus(HttpStatus.CREATED)
    public RecordSummary createRecord(@PathVariable Long patientId, @Valid @RequestBody CreateRecordRequest body,
                                      Authentication authentication) {
        Long actor = actorId(authentication);
        UserAccount user = users.findById(actor).orElseThrow();
        if (user.getRole() == Role.DOCTOR && user.isVerified()) {
            // Verified doctors have clinic-wide record access.
        } else {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified doctor account is required");
        }
        RecordSummary record = summary(ehr.add(patientId, actor, body.title(), body.content(),
                body.disease(), body.treatmentPlan(), body.medicineUsed(), body.encounterType(),
                body.treatmentDays(), body.billNumber(), body.billAmount(), body.recordType()));
        audit.record(actor, patientId, "RECORD_CREATED", record.contentHash());
        return record;
    }

    @GetMapping("/patients/{patientId}/records")
    public java.util.List<RecordSummary> listRecords(@PathVariable Long patientId,
                                                     Authentication authentication) {
        Long actor = actorId(authentication);
        UserAccount user = users.findById(actor).orElseThrow();
        if (user.getRole() == Role.PATIENT && actor.equals(patientId)) {
            java.util.List<RecordSummary> result = ehr.list(patientId).stream().map(this::patientSummary).toList();
            audit.record(actor, patientId, "RECORD_LISTED", null);
            return result;
        }
        if (user.getRole() == Role.ADMIN) {
            java.util.List<RecordSummary> result = ehr.list(patientId).stream().map(this::summary).toList();
            audit.record(actor, patientId, "RECORD_LISTED", null);
            return result;
        }
        requireVerifiedDoctor(actor);
        java.util.List<RecordSummary> result = ehr.list(patientId).stream().map(this::summary).toList();
        audit.record(actor, patientId, "RECORD_LISTED", null);
        return result;
    }

    @GetMapping("/patients/{patientId}/records/{recordId}")
    public RecordResponse readRecord(@PathVariable Long patientId, @PathVariable Long recordId,
                                     Authentication authentication) {
        Long actor = actorId(authentication);
        UserAccount user = users.findById(actor).orElseThrow();
        if (user.getRole() == Role.PATIENT && actor.equals(patientId)) {
            RecordResponse result = patientRead(ehr.find(recordId, patientId));
            audit.record(actor, patientId, "RECORD_READ", result.contentHash());
            return result;
        }
        if (user.getRole() == Role.ADMIN) {
            RecordResponse result = read(ehr.find(recordId, patientId));
            audit.record(actor, patientId, "RECORD_READ", result.contentHash());
            return result;
        }
        requireVerifiedDoctor(actor);
        RecordResponse result = read(ehr.find(recordId, patientId));
        audit.record(actor, patientId, "RECORD_READ", result.contentHash());
        return result;
    }

    @GetMapping("/doctor/records")
    public java.util.List<RecordSummary> doctorListAllRecords(Authentication authentication) {
        Long actor = actorId(authentication);
        requireVerifiedDoctor(actor);
        audit.record(actor, null, "ALL_RECORDS_LISTED", null);
        return ehr.listAll().stream().map(this::summary).toList();
    }

    @GetMapping("/admin/records")
    public java.util.List<RecordSummary> adminListAllRecords(Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.ADMIN);
        audit.record(actor, null, "ALL_RECORDS_LISTED", null);
        return ehr.listAll().stream().map(this::summary).toList();
    }

    @GetMapping("/patients/{patientId}/records/{recordId}/download")
    public RecordResponse downloadPatientRecord(@PathVariable Long patientId, @PathVariable Long recordId,
                                                Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.PATIENT);
        if (!actor.equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Patients may only download their own records");
        }
        MedicalRecord record = ehr.find(recordId, patientId);
        UserAccount patient = users.findById(patientId).orElseThrow();
        RecordResponse result = new RecordResponse(record.getId(), patientId, record.getTitle(),
                ehr.read(recordId, patientId), record.getContentHash(), record.getCreatedAt(),
                record.getDisease(), record.getTreatmentPlan(), storage.decryptText(record.getMedicineUsedEncrypted()),
                patient.getDisplayName(), patient.getAge(), null, null, record.getRecordType(),
                record.getEncounterType(), record.getTreatmentDays(), record.getBillNumber(), record.getBillAmount());
        audit.record(actor, patientId, "RECORD_DOWNLOADED", result.contentHash());
        return result;
    }

    @PutMapping("/patients/{patientId}/records/{recordId}")
    public RecordSummary updateRecord(@PathVariable Long patientId, @PathVariable Long recordId,
                                      @Valid @RequestBody CreateRecordRequest body,
                                      Authentication authentication) {
        Long actor = actorId(authentication);
        UserAccount user = users.findById(actor).orElseThrow();
        if (user.getRole() == Role.DOCTOR && user.isVerified()) {
            // Verified doctors have clinic-wide record access.
        } else if (user.getRole() != Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Doctor or administrator access is required");
        }
        MedicalRecord record = ehr.update(recordId, patientId, body.title(), body.content(),
                body.disease(), body.treatmentPlan(), body.medicineUsed(), body.encounterType(),
                body.treatmentDays(), body.billNumber(), body.billAmount(), body.recordType());
        audit.record(actor, patientId, "RECORD_UPDATED", record.getContentHash());
        return summary(record);
    }

    @DeleteMapping("/patients/{patientId}/records/{recordId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRecord(@PathVariable Long patientId, @PathVariable Long recordId,
                             Authentication authentication) {
        Long actor = actorId(authentication);
        UserAccount user = users.findById(actor).orElseThrow();
        if (user.getRole() == Role.DOCTOR && user.isVerified()) {
            // Verified doctors have clinic-wide record access.
        } else if (user.getRole() != Role.ADMIN) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified doctor or administrator access is required");
        }
        ehr.delete(recordId, patientId);
        audit.record(actor, patientId, user.getRole() == Role.ADMIN ? "ADMIN_RECORD_DELETED" : "RECORD_DELETED", null);
    }

    @GetMapping("/admin/patients/{patientId}/records")
    public java.util.List<RecordSummary> adminListPatientRecords(@PathVariable Long patientId,
                                                                  Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.ADMIN);
        users.findById(patientId).filter(user -> user.getRole() == Role.PATIENT)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found"));
        return ehr.list(patientId).stream().map(this::summary).toList();
    }

    @PostMapping("/admin/patients/{patientId}/records")
    @ResponseStatus(HttpStatus.CREATED)
    public RecordSummary adminCreateRecord(@PathVariable Long patientId,
                                           @Valid @RequestBody CreateRecordRequest body,
                                           Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.ADMIN);
        RecordSummary record = summary(ehr.add(patientId, actor, body.title(), body.content(),
                body.disease(), body.treatmentPlan(), body.medicineUsed(), body.encounterType(),
                body.treatmentDays(), body.billNumber(), body.billAmount(), body.recordType()));
        audit.record(actor, patientId, "ADMIN_RECORD_CREATED", record.contentHash());
        return record;
    }

    @PostMapping("/patients/{patientId}/grants")
    @ResponseStatus(HttpStatus.CREATED)
    public void createGrant(@PathVariable Long patientId, Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.PATIENT);
        if (!actor.equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Patients may only grant access to their records");
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Only the patient's creating doctor receives automatic access; administrators authorize other doctors");
    }

    @GetMapping("/patients/{patientId}/grants")
    public java.util.List<GrantResponse> listGrants(@PathVariable Long patientId, Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.PATIENT);
        if (!actor.equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your grants");
        }
        java.util.List<GrantResponse> result = access.list(patientId).stream()
                .map(g -> new GrantResponse(g.getId(), g.getDoctor().getId(),
                        g.getDoctor().getEmail(),
                        g.getSource() == null ? "LEGACY" : g.getSource().name(),
                        g.getExpiresAt(), g.getRevokedAt())).toList();
        audit.record(actor, patientId, "GRANTS_LISTED", null);
        return result;
    }

    @DeleteMapping("/patients/{patientId}/grants/{grantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeGrant(@PathVariable Long patientId, @PathVariable Long grantId,
                            Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.PATIENT);
        if (!actor.equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your grants");
        }
        access.revoke(patientId, grantId);
        audit.record(actor, patientId, "GRANT_REVOKED", null);
    }

    @GetMapping("/patients/{patientId}/access-history")
    public java.util.List<AccessLogResponse> accessHistory(@PathVariable Long patientId,
                                                           Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.PATIENT);
        if (!actor.equals(patientId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your access history");
        }
        return audit.patientHistory(patientId).stream()
                .map(log -> new AccessLogResponse(log.getCreatedAt(), log.getAction(), log.getOutcome(),
                        log.getActor() == null ? null : log.getActor().getEmail(), log.getEventHash()))
                .toList();
    }

    @PostMapping("/admin/doctors/{doctorId}/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void verifyDoctor(@PathVariable Long doctorId, Authentication authentication) {
        Long actor = actorId(authentication);
        requireRole(actor, Role.ADMIN);
        UserAccount doctor = users.findById(doctorId)
                .filter(account -> account.getRole() == Role.DOCTOR)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Doctor not found"));
        doctor.setVerified(true);
        users.save(doctor);
        audit.record(actor, null, "DOCTOR_VERIFIED", null);
    }

    @GetMapping("/chain")
    public java.util.Map<String, Object> chain(Authentication authentication) {
        requireRole(actorId(authentication), Role.ADMIN);
        return java.util.Map.of("valid", ledger.verify(), "blocks", ledger.allBlocks());
    }

    private RecordSummary summary(MedicalRecord r) {
        UserAccount patient = users.findById(r.getPatient().getId()).orElseThrow();
        return new RecordSummary(r.getId(), patient.getId(), r.getTitle(), r.getContentHash(), r.getCreatedAt(),
                r.getDisease(), r.getTreatmentPlan(), storage.decryptText(r.getMedicineUsedEncrypted()),
                patient.getDisplayName(), patient.getAge(),
                storage.decryptText(patient.getMobileNumberEncrypted()),
                storage.decryptText(patient.getNationalIdEncrypted()), r.getRecordType(), r.getEncounterType(), r.getTreatmentDays(),
                r.getBillNumber(), r.getBillAmount());
    }

    private RecordSummary patientSummary(MedicalRecord r) {
        UserAccount patient = users.findById(r.getPatient().getId()).orElseThrow();
        return new RecordSummary(r.getId(), patient.getId(), r.getTitle(), null, r.getCreatedAt(),
                r.getDisease(), null, storage.decryptText(r.getMedicineUsedEncrypted()),
                patient.getDisplayName(), patient.getAge(),
                null, null, r.getRecordType(), r.getEncounterType(), r.getTreatmentDays(), r.getBillNumber(), r.getBillAmount());
    }

    private RecordResponse patientRead(MedicalRecord r) {
        UserAccount patient = users.findById(r.getPatient().getId()).orElseThrow();
        return new RecordResponse(r.getId(), patient.getId(), r.getTitle(), null, null, r.getCreatedAt(),
                r.getDisease(), null, storage.decryptText(r.getMedicineUsedEncrypted()),
                patient.getDisplayName(), patient.getAge(),
                null, null, r.getRecordType(), r.getEncounterType(), r.getTreatmentDays(), r.getBillNumber(), r.getBillAmount());
    }

    private RecordResponse read(MedicalRecord r) {
        UserAccount patient = users.findById(r.getPatient().getId()).orElseThrow();
        return new RecordResponse(r.getId(), patient.getId(), r.getTitle(),
                ehr.read(r.getId(), patient.getId()), r.getContentHash(), r.getCreatedAt(),
                r.getDisease(), r.getTreatmentPlan(), storage.decryptText(r.getMedicineUsedEncrypted()),
                patient.getDisplayName(), patient.getAge(),
                storage.decryptText(patient.getMobileNumberEncrypted()),
                storage.decryptText(patient.getNationalIdEncrypted()), r.getRecordType(), r.getEncounterType(), r.getTreatmentDays(),
                r.getBillNumber(), r.getBillAmount());
    }

    private Long actorId(Authentication authentication) {
        return Long.valueOf(authentication.getName());
    }

    private void requireRole(Long id, Role expected) {
        UserAccount user = users.findById(id).orElseThrow();
        if (user.getRole() != expected) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This operation requires " + expected);
        }
    }

    private void requireVerifiedDoctor(Long id) {
        UserAccount doctor = users.findById(id).orElseThrow();
        if (doctor.getRole() != Role.DOCTOR || !doctor.isVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verified doctor account is required");
        }
    }
}
