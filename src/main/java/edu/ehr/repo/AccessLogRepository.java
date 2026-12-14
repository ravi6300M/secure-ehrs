package edu.ehr.repo;

import edu.ehr.domain.AccessLog;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

public interface AccessLogRepository extends JpaRepository<AccessLog, Long> {
    List<AccessLog> findTop100ByPatientIdOrderByCreatedAtDesc(Long patientId);
    @Transactional
    void deleteByPatientId(Long patientId);
    @Transactional
    void deleteByActorId(Long actorId);
}
