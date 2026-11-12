package edu.shsu.minisiem.administration.service;

import edu.shsu.minisiem.administration.model.AuditEntry;
import edu.shsu.minisiem.administration.repository.AuditRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
public class AuditService {

    private final AuditRepository auditRepository;

    public AuditService(AuditRepository auditRepository) {
        this.auditRepository = auditRepository;
    }

    @Transactional
    public void logAction(long actorUserId, String actorUsername, String action,
                          String targetType, String targetid, OffsetDateTime occurredAt, String outcome, String detailsJson) {

        AuditEntry entry = new AuditEntry(
            actorUserId,
            actorUsername,
            action,
            targetType,
            targetid,
            occurredAt,
            outcome,
            detailsJson
        );

        auditRepository.save(entry);
    }
}
