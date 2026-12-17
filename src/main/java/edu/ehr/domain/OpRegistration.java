package edu.ehr.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

@Entity
@Table(name = "op_registrations")
public class OpRegistration {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "doctor_id", nullable = false)
    private UserAccount doctor;
    @Column(name = "patient_name_encrypted", nullable = false, length = 2048)
    private String patientNameEncrypted;
    @Column(name = "email_encrypted", length = 2048)
    private String emailEncrypted;
    @Column(name = "mobile_number_encrypted", nullable = false, length = 2048)
    private String mobileNumberEncrypted;
    @Column(nullable = false)
    private Integer age;
    @Column(name = "requested_date", nullable = false)
    private LocalDate requestedDate;
    @Column(name = "requested_time", nullable = false)
    private LocalTime requestedTime;
    @Column(name = "treatment_type", nullable = false, length = 40)
    private String treatmentType;
    @Column(name = "treatment_request_encrypted", nullable = false, length = 4096)
    private String treatmentRequestEncrypted;
    @Column(nullable = false, length = 20)
    private String status = "PENDING";
    @Column(name = "doctor_response_encrypted", length = 4096)
    private String doctorResponseEncrypted;
    @Column(name = "sms_status", nullable = false, length = 20)
    private String smsStatus = "PENDING";
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected OpRegistration() { }
    public OpRegistration(UserAccount doctor, String patientNameEncrypted, String emailEncrypted,
                          String mobileNumberEncrypted, Integer age, LocalDate requestedDate,
                          LocalTime requestedTime, String treatmentType, String treatmentRequestEncrypted) {
        this.doctor = doctor;
        this.patientNameEncrypted = patientNameEncrypted;
        this.emailEncrypted = emailEncrypted;
        this.mobileNumberEncrypted = mobileNumberEncrypted;
        this.age = age;
        this.requestedDate = requestedDate;
        this.requestedTime = requestedTime;
        this.treatmentType = treatmentType;
        this.treatmentRequestEncrypted = treatmentRequestEncrypted;
    }
    public Long getId() { return id; }
    public UserAccount getDoctor() { return doctor; }
    public String getPatientNameEncrypted() { return patientNameEncrypted; }
    public String getEmailEncrypted() { return emailEncrypted; }
    public String getMobileNumberEncrypted() { return mobileNumberEncrypted; }
    public Integer getAge() { return age; }
    public LocalDate getRequestedDate() { return requestedDate; }
    public LocalTime getRequestedTime() { return requestedTime; }
    public String getTreatmentType() { return treatmentType; }
    public String getTreatmentRequestEncrypted() { return treatmentRequestEncrypted; }
    public String getStatus() { return status; }
    public String getDoctorResponseEncrypted() { return doctorResponseEncrypted; }
    public String getSmsStatus() { return smsStatus; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public String getRegistrationNumber() { return "OP" + String.format("%08d", id); }
    public void setSmsStatus(String smsStatus) { this.smsStatus = smsStatus; }
    public void respond(String status, String encryptedResponse) {
        this.status = status;
        this.doctorResponseEncrypted = encryptedResponse;
        this.updatedAt = Instant.now();
    }
}
