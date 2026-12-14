package edu.ehr.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "access_logs", indexes = @Index(name = "idx_access_logs_patient", columnList = "patient_id, created_at"))
public class AccessLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "actor_id")
    private UserAccount actor;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id")
    private UserAccount patient;

    @Column(nullable = false, length = 80)
    private String action;

    @Column(nullable = false, length = 20)
    private String outcome;

    @Column(name = "event_hash", length = 64)
    private String eventHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected AccessLog() { }

    public AccessLog(UserAccount actor, UserAccount patient, String action, String outcome, String eventHash) {
        this.actor = actor;
        this.patient = patient;
        this.action = action;
        this.outcome = outcome;
        this.eventHash = eventHash;
    }

    public Long getId() { return id; }
    public UserAccount getActor() { return actor; }
    public UserAccount getPatient() { return patient; }
    public String getAction() { return action; }
    public String getOutcome() { return outcome; }
    public String getEventHash() { return eventHash; }
    public Instant getCreatedAt() { return createdAt; }
}
