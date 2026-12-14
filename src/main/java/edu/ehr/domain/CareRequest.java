package edu.ehr.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "care_requests")
public class CareRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    @Column(name = "record_id")
    private Long recordId;

    @Column(name = "request_type", nullable = false, length = 30)
    private String requestType;

    @Column(nullable = false, length = 1200)
    private String message;

    @Column(length = 1200)
    private String response;

    @Column(name = "request_data_encrypted", length = 4096)
    private String requestDataEncrypted;

    @Column(name = "requested_password_hash", length = 100)
    private String requestedPasswordHash;

    @Column(nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected CareRequest() { }

    public CareRequest(Long patientId, Long doctorId, Long recordId, String requestType, String message) {
        this.patientId = patientId;
        this.doctorId = doctorId;
        this.recordId = recordId;
        this.requestType = requestType;
        this.message = message;
    }

    public Long getId() { return id; }
    public Long getPatientId() { return patientId; }
    public Long getDoctorId() { return doctorId; }
    public Long getRecordId() { return recordId; }
    public String getRequestType() { return requestType; }
    public String getMessage() { return message; }
    public String getResponse() { return response; }
    public String getRequestDataEncrypted() { return requestDataEncrypted; }
    public String getRequestedPasswordHash() { return requestedPasswordHash; }
    public String getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }

    public void decide(String status, String response) {
        this.status = status;
        this.response = response;
        this.updatedAt = Instant.now();
    }

    public void setRequestDataEncrypted(String requestDataEncrypted) {
        this.requestDataEncrypted = requestDataEncrypted;
    }

    public void setRequestedPasswordHash(String requestedPasswordHash) {
        this.requestedPasswordHash = requestedPasswordHash;
    }
}
