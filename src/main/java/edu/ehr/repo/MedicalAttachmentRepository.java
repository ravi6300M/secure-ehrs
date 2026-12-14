package edu.ehr.repo;

import edu.ehr.domain.MedicalAttachment;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MedicalAttachmentRepository extends JpaRepository<MedicalAttachment, Long> {
    List<MedicalAttachment> findByRecord_IdOrderByCreatedAtDesc(Long recordId);
}
