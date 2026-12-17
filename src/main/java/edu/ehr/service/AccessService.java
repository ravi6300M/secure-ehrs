package edu.ehr.service;

import edu.ehr.domain.AccessGrant;
import edu.ehr.domain.Role;
import edu.ehr.domain.UserAccount;
import edu.ehr.repo.AccessGrantRepository;
import edu.ehr.repo.UserAccountRepository;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccessService {
    private final AccessGrantRepository grants;
    private final UserAccountRepository users;
    private final SecureRandom random = new SecureRandom();

    public AccessService(AccessGrantRepository grants, UserAccountRepository users) {
        this.grants = grants;
        this.users = users;
    }

    public AccessGrant create(Long patientId, String doctorEmail, long hours, AccessGrant.Source source) {
        if (hours < 1 || hours > 168) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Grant duration must be 1-168 hours");
        }
        if (source == null) {
            throw new IllegalArgumentException("Grant source is required");
        }
        UserAccount patient = users.findById(patientId)
                .filter(user -> user.getRole() == Role.PATIENT)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Patient not found"));
        UserAccount doctor = users.findByEmailIgnoreCase(doctorEmail)
                .filter(u -> u.getRole() == Role.DOCTOR && u.isVerified())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Verified doctor account not found"));
        byte[] bytes = new byte[32];
        String tokenHash;
        do {
            random.nextBytes(bytes);
            tokenHash = java.util.HexFormat.of().formatHex(bytes);
        } while (grants.findByTokenHash(tokenHash).isPresent());
        return grants.save(new AccessGrant(patient, doctor, tokenHash,
                Instant.now().plus(Duration.ofHours(hours)), source));
    }

    public AccessGrant requireActive(Long patientId, Long doctorId) {
        return grants.findByPatient_IdAndDoctor_IdAndRevokedAtIsNullAndExpiresAtAfter(
                        patientId, doctorId, Instant.now()).stream()
                .filter(grant -> grant.getSource() == AccessGrant.Source.CREATOR_DOCTOR
                        || grant.getSource() == AccessGrant.Source.ADMINISTRATOR
                        || grant.getSource() == AccessGrant.Source.PATIENT_SELECTION)
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "A creator or administrator access grant is required for this patient"));
    }

    public void revoke(Long patientId, Long grantId) {
        AccessGrant grant = grants.findById(grantId)
                .filter(g -> g.getPatient().getId().equals(patientId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Grant not found"));
        grant.revoke();
        grants.save(grant);
    }

    public java.util.List<AccessGrant> list(Long patientId) {
        return grants.findByPatientIdOrderByCreatedAtDesc(patientId);
    }
}
