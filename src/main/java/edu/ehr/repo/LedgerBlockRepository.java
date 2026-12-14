package edu.ehr.repo;

import edu.ehr.domain.LedgerBlock;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LedgerBlockRepository extends JpaRepository<LedgerBlock, Long> {
    Optional<LedgerBlock> findTopByOrderByHeightDesc();
}
