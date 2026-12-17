package edu.ehr.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "access_grants", indexes = @Index(name = "idx_grant_token_hash", columnList = "token_hash", unique = true))
public class AccessGrant {
    public enum Source {
        CREATOR_DOCTOR,
        ADMINISTRATOR,
        PATIENT_SELECTION
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private UserAccount patient;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "doctor_id", nullable = false)
    private UserAccount doctor;

    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    private String tokenHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "grant_source", length = 24)
    private Source source;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected AccessGrant() { }

    public AccessGrant(UserAccount patient, UserAccount doctor, String tokenHash, Instant expiresAt,
                       Source source) {
        this.patient = patient;
        this.doctor = doctor;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
        this.source = source;
    }

    public Long getId() { return id; }
    public UserAccount getPatient() { return patient; }
    public UserAccount getDoctor() { return doctor; }
    public String getTokenHash() { return tokenHash; }
    public Source getSource() { return source; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public Instant getCreatedAt() { return createdAt; }
    public void revoke() { this.revokedAt = Instant.now(); }
    public boolean isActiveAt(Instant now) { return revokedAt == null && expiresAt.isAfter(now); }
}
