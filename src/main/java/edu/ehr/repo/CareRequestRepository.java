package edu.ehr.repo;

import edu.ehr.domain.CareRequest;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CareRequestRepository extends JpaRepository<CareRequest, Long> {
    List<CareRequest> findByPatientIdOrderByCreatedAtDesc(Long patientId);
    List<CareRequest> findByDoctorIdOrderByCreatedAtDesc(Long doctorId);
    List<CareRequest> findByRequestTypeAndStatusOrderByCreatedAtDesc(String requestType, String status);
    List<CareRequest> findByStatusOrderByCreatedAtDesc(String status);
    List<CareRequest> findByPatientIdOrDoctorId(Long patientId, Long doctorId);
}
