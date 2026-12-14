package edu.ehr.repo;

import edu.ehr.domain.AccessGrant;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccessGrantRepository extends JpaRepository<AccessGrant, Long> {
    Optional<AccessGrant> findByTokenHash(String tokenHash);
    List<AccessGrant> findByPatient_IdAndDoctor_IdAndRevokedAtIsNullAndExpiresAtAfter(
            Long patientId, Long doctorId, Instant now);
    @EntityGraph(attributePaths = {"patient", "doctor"})
    List<AccessGrant> findByPatientIdOrderByCreatedAtDesc(Long patientId);
    List<AccessGrant> findByDoctorId(Long doctorId);
}
