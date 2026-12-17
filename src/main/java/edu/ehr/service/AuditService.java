package edu.ehr.service;

import edu.ehr.domain.AccessLog;
import edu.ehr.repo.AccessLogRepository;
import edu.ehr.repo.UserAccountRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {
    private final AccessLogRepository logs;
    private final UserAccountRepository users;

    public AuditService(AccessLogRepository logs, UserAccountRepository users) {
        this.logs = logs;
        this.users = users;
    }

    @Transactional
    public void record(Long actorId, Long patientId, String action, String eventHash) {
        var actor = actorId == null ? null : users.findById(actorId).orElse(null);
        var patient = patientId == null ? null : users.findById(patientId).orElse(null);
        logs.save(new AccessLog(actor, patient, action, "SUCCESS", eventHash));
    }

    @Transactional
    public void recordRequest(Long actorId, Long patientId, String action, String outcome) {
        var actor = actorId == null ? null : users.findById(actorId).orElse(null);
        var patient = patientId == null ? null : users.findById(patientId).orElse(null);
        logs.save(new AccessLog(actor, patient, action, outcome, null));
    }

    @Transactional(readOnly = true)
    public List<AccessLog> patientHistory(Long patientId) {
        return logs.findTop100ByPatientIdOrderByCreatedAtDesc(patientId);
    }
}
