package edu.shsu.minisiem.administration.service;

import edu.shsu.minisiem.administration.model.AuditEntry;
import edu.shsu.minisiem.administration.repository.AuditRepository;
import java.time.OffsetDateTime;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * William's audit-writing service. This is intentionally insert-only.
 * A separate transaction retains a failure audit even when the caller fails/rolls back.
 * Only committed user IDs may be referenced (DB foreign-key requirement).
 */
@Service
public class AuditService {
    private final AuditRepository auditRepository;
    private final JsonMapper json;

    public AuditService(AuditRepository auditRepository, JsonMapper json) {
        this.auditRepository = auditRepository;
        this.json = json;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logAction(Long actorUserId, String actorUsername, String action,
                          String targetType, String targetId, OffsetDateTime occurredAt,
                          String outcome, String detailsJson) {
        // The table has non-null and length checks; validate before reaching PostgreSQL.
        String safeName = actorUsername == null || actorUsername.isBlank() ? "<unknown>" : actorUsername.strip();
        safeName = safeName.replace("\u0000", "?");
        if (safeName.length() > 100) safeName = safeName.substring(0, 100);
        requireText(action, "action");
        requireText(targetType, "targetType");
        requireText(targetId, "targetId");
        if (!"SUCCESS".equals(outcome) && !"FAILURE".equals(outcome)) {
            throw new IllegalArgumentException("Audit outcome must be SUCCESS or FAILURE");
        }
        if (detailsJson != null) {
            try {
                var parsed = json.readTree(detailsJson);
                if (parsed == null || !parsed.isObject()) {
                    throw new IllegalArgumentException("Audit details must be a JSON object");
                }
            } catch (JacksonException e) {
                throw new IllegalArgumentException("Audit details must be valid JSON", e);
            }
        }
        AuditEntry entry = new AuditEntry(actorUserId, safeName, action, targetType,
                targetId, occurredAt, outcome, detailsJson);
        // saveAndFlush ensures the database validates the JSONB value and FK here.
        auditRepository.saveAndFlush(entry);
    }

    private static void requireText(String value, String field) {
        if (value == null || value.isBlank() || value.length() > 100) {
            throw new IllegalArgumentException("Audit " + field + " must be 1-100 characters");
        }
    }
}
