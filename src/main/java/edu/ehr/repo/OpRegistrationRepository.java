package edu.ehr.repo;

import edu.ehr.domain.OpRegistration;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OpRegistrationRepository extends JpaRepository<OpRegistration, Long> {
    List<OpRegistration> findAllByOrderByCreatedAtDesc();
    List<OpRegistration> findByDoctorIdOrderByCreatedAtDesc(Long doctorId);
}
