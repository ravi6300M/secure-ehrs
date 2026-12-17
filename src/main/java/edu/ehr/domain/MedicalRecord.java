package edu.ehr.domain;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "medical_records")
public class MedicalRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private UserAccount patient;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false)
    private UserAccount createdBy;

    @Column(name = "storage_key", nullable = false, unique = true, length = 80)
    private String storageKey;

    @Column(name = "content_hash", nullable = false, length = 64)
    private String contentHash;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(name = "record_type", nullable = false, length = 32)
    @org.hibernate.annotations.ColumnDefault("'GENERAL'")
    private String recordType = "GENERAL";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(length = 160)
    private String disease;

    @Column(name = "treatment_plan", length = 1000)
    private String treatmentPlan;

    @Column(name = "medicine_used_encrypted", length = 4096)
    private String medicineUsedEncrypted;

    @Column(name = "encounter_type", length = 2)
    private String encounterType = "OP";

    @Column(name = "treatment_days")
    private Integer treatmentDays;

    @Column(name = "bill_number", length = 80)
    private String billNumber;

    @Column(name = "bill_amount", precision = 12, scale = 2)
    private BigDecimal billAmount;

    protected MedicalRecord() { }

    public MedicalRecord(UserAccount patient, UserAccount createdBy, String storageKey,
                         String contentHash, String title) {
        this.patient = patient;
        this.createdBy = createdBy;
        this.storageKey = storageKey;
        this.contentHash = contentHash;
        this.title = title;
    }

    public Long getId() { return id; }
    public UserAccount getPatient() { return patient; }
    public UserAccount getCreatedBy() { return createdBy; }
    public String getContentHash() { return contentHash; }
    public String getTitle() { return title; }
    public String getRecordType() { return recordType; }
    public Instant getCreatedAt() { return createdAt; }
    public String getStorageKey() { return storageKey; }
    public String getDisease() { return disease; }
    public String getTreatmentPlan() { return treatmentPlan; }
    public String getMedicineUsedEncrypted() { return medicineUsedEncrypted; }
    public String getEncounterType() { return encounterType; }
    public Integer getTreatmentDays() { return treatmentDays; }
    public String getBillNumber() { return billNumber; }
    public BigDecimal getBillAmount() { return billAmount; }
    public void setTitle(String title) { this.title = title; }
    public void setRecordType(String recordType) { this.recordType = recordType; }
    public void setDisease(String disease) { this.disease = disease; }
    public void setTreatmentPlan(String treatmentPlan) { this.treatmentPlan = treatmentPlan; }
    public void setMedicineUsedEncrypted(String medicineUsedEncrypted) {
        this.medicineUsedEncrypted = medicineUsedEncrypted;
    }
    public void setContentHash(String contentHash) { this.contentHash = contentHash; }
    public void setEncounterType(String encounterType) { this.encounterType = encounterType; }
    public void setTreatmentDays(Integer treatmentDays) { this.treatmentDays = treatmentDays; }
    public void setBillNumber(String billNumber) { this.billNumber = billNumber; }
    public void setBillAmount(BigDecimal billAmount) { this.billAmount = billAmount; }
}
