package edu.ehr.service;

import edu.ehr.domain.MedicalRecord;
import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.MedicalRecordRepository;
import edu.ehr.repo.MedicalAttachmentRepository;
import edu.ehr.repo.UserAccountRepository;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EhrService {
    private final MedicalRecordRepository records;
    private final UserAccountRepository users;
    private final RecordStorage storage;
    private final LedgerService ledger;
    private final MedicalAttachmentRepository attachments;

    public EhrService(MedicalRecordRepository records, UserAccountRepository users,
                      RecordStorage storage, LedgerService ledger,
                      MedicalAttachmentRepository attachments) {
        this.records = records;
        this.users = users;
        this.storage = storage;
        this.ledger = ledger;
        this.attachments = attachments;
    }

    @Transactional
    public MedicalRecord add(Long patientId, Long authorId, String title, String content) {
        return add(patientId, authorId, title, content, null, null);
    }

    @Transactional
    public MedicalRecord add(Long patientId, Long authorId, String title, String content,
                             String disease, String treatmentPlan) {
        return add(patientId, authorId, title, content, disease, treatmentPlan,
                null, "OP", null, null, null);
    }

    @Transactional
    public MedicalRecord add(Long patientId, Long authorId, String title, String content,
                             String disease, String treatmentPlan, String medicineUsed,
                             String encounterType, Integer treatmentDays, String billNumber,
                             BigDecimal billAmount) {
        return add(patientId, authorId, title, content, disease, treatmentPlan, medicineUsed,
                encounterType, treatmentDays, billNumber, billAmount, "GENERAL");
    }

    @Transactional
    public MedicalRecord add(Long patientId, Long authorId, String title, String content,
                             String disease, String treatmentPlan, String medicineUsed,
                             String encounterType, Integer treatmentDays, String billNumber,
                             BigDecimal billAmount, String recordType) {
        UserAccount patient = users.findById(patientId)
                .filter(u -> u.getRole() == Role.PATIENT)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found"));
        UserAccount author = users.findById(authorId).orElseThrow();
        String normalizedTitle = title == null ? "" : title.trim();
        if (normalizedTitle.isEmpty() || normalizedTitle.length() > 120 || content == null
                || content.isBlank() || content.getBytes(StandardCharsets.UTF_8).length > 1_000_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Title is required (max 120 chars); record content must be 1-1,000,000 bytes");
        }
        byte[] payload = content.getBytes(StandardCharsets.UTF_8);
        String hash = Hashing.sha256(content);
        String storageId = UUID.randomUUID().toString();
        MedicalRecord record = new MedicalRecord(patient, author, storageId, hash, normalizedTitle);
        record.setDisease(disease == null ? null : disease.trim());
        record.setTreatmentPlan(treatmentPlan == null ? null : treatmentPlan.trim());
        record.setMedicineUsedEncrypted(storage.encryptText(trimToNull(medicineUsed)));
        applyDetails(record, encounterType, treatmentDays, billNumber, billAmount, recordType);
        storage.store(storageId, payload);
        record = records.save(record);
        ledger.append(Hashing.sha256("RECORD_CREATED|" + record.getId() + "|" + hash));
        return record;
    }

    @Transactional(readOnly = true)
    public java.util.List<MedicalRecord> list(Long patientId) {
        return records.findByPatientIdOrderByCreatedAtDesc(patientId);
    }

    @Transactional(readOnly = true)
    public java.util.List<MedicalRecord> listAll() {
        return records.findAll(org.springframework.data.domain.Sort.by(
                org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
    }

    @Transactional(readOnly = true)
    public String read(Long recordId, Long patientId) {
        MedicalRecord record = records.findById(recordId)
                .filter(r -> r.getPatient().getId().equals(patientId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Record not found"));
        byte[] plaintext = storage.read(record.getStorageKey());
        if (!Hashing.sha256(new String(plaintext, StandardCharsets.UTF_8)).equals(record.getContentHash())) {
            throw new IllegalStateException("Record integrity verification failed");
        }
        return new String(plaintext, StandardCharsets.UTF_8);
    }

    @Transactional(readOnly = true)
    public MedicalRecord find(Long recordId, Long patientId) {
        return records.findById(recordId)
                .filter(r -> r.getPatient().getId().equals(patientId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Record not found"));
    }

    @Transactional
    public MedicalRecord update(Long recordId, Long patientId, String title, String content,
                                String disease, String treatmentPlan) {
        return update(recordId, patientId, title, content, disease, treatmentPlan,
                null, "OP", null, null, null);
    }

    @Transactional
    public MedicalRecord update(Long recordId, Long patientId, String title, String content,
                                String disease, String treatmentPlan, String medicineUsed,
                                String encounterType, Integer treatmentDays, String billNumber,
                                BigDecimal billAmount) {
        return update(recordId, patientId, title, content, disease, treatmentPlan, medicineUsed,
                encounterType, treatmentDays, billNumber, billAmount, null);
    }

    @Transactional
    public MedicalRecord update(Long recordId, Long patientId, String title, String content,
                                String disease, String treatmentPlan, String medicineUsed,
                                String encounterType, Integer treatmentDays, String billNumber,
                                BigDecimal billAmount, String recordType) {
        MedicalRecord record = find(recordId, patientId);
        String normalizedTitle = title == null ? "" : title.trim();
        if (normalizedTitle.isEmpty() || normalizedTitle.length() > 120 || content == null
                || content.isBlank() || content.getBytes(StandardCharsets.UTF_8).length > 1_000_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Title is required (max 120 chars); record content must be 1-1,000,000 bytes");
        }
        record.setDisease(disease == null ? null : disease.trim());
        record.setTreatmentPlan(treatmentPlan == null ? null : treatmentPlan.trim());
        record.setMedicineUsedEncrypted(storage.encryptText(trimToNull(medicineUsed)));
        applyDetails(record, encounterType, treatmentDays, billNumber, billAmount,
                recordType == null ? record.getRecordType() : recordType);
        record.setTitle(normalizedTitle);
        record.setContentHash(Hashing.sha256(content));
        storage.store(record.getStorageKey(), content.getBytes(StandardCharsets.UTF_8));
        return records.save(record);
    }

    @Transactional
    public void delete(Long recordId, Long patientId) {
        MedicalRecord record = find(recordId, patientId);
        for (var attachment : attachments.findByRecord_IdOrderByCreatedAtDesc(recordId)) {
            storage.delete(attachment.getStorageKey());
            attachments.delete(attachment);
        }
        storage.delete(record.getStorageKey());
        records.delete(record);
    }

    private void applyDetails(MedicalRecord record, String encounterType, Integer treatmentDays,
                              String billNumber, BigDecimal billAmount, String recordType) {
        String type = encounterType == null || encounterType.isBlank()
                ? "OP" : encounterType.trim().toUpperCase(java.util.Locale.ROOT);
        if (!type.equals("OP") && !type.equals("IP")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Encounter type must be OP or IP");
        }
        String category = recordType == null || recordType.isBlank()
                ? "GENERAL" : recordType.trim().toUpperCase(java.util.Locale.ROOT);
        if (!java.util.Set.of("GENERAL", "VISIT_NOTE", "CONSULTATION_NOTE", "PROGRESS_NOTE",
                "DIAGNOSIS", "PRESCRIPTION", "MEDICATION_LIST", "LAB_RESULT", "LAB_REPORT",
                "IMAGING", "IMAGING_REPORT", "PROCEDURE_REPORT", "DISCHARGE_SUMMARY",
                "REFERRAL_LETTER", "IMMUNIZATION", "OTHER").contains(category)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported medical record type");
        }
        if (treatmentDays != null && (treatmentDays < 0 || treatmentDays > 3650)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Treatment duration must be from 0 to 3650 days");
        }
        if (billAmount != null && (billAmount.signum() < 0 || billAmount.precision() > 12
                || billAmount.scale() > 2)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bill amount must be non-negative with 2 decimals max");
        }
        record.setEncounterType(type);
        record.setRecordType(category);
        record.setTreatmentDays(treatmentDays);
        record.setBillNumber(trimToNull(billNumber));
        record.setBillAmount(billAmount);
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
