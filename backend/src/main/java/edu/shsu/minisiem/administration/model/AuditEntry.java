package edu.shsu.minisiem.administration.model;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.ColumnTransformer;

/** William's append-only audit record, mapped to the existing Flyway audit_entry table. */
@Entity
@Table(name = "audit_entry")
public class AuditEntry {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private Long auditId;

    // Null is intentional for an unsuccessful login with an unknown username.
    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "actor_name_at_time", nullable = false, length = 100)
    private String actorNameAtTime;

    @Column(name = "action", nullable = false, length = 100)
    private String action;

    @Column(name = "target_type", nullable = false, length = 100)
    private String targetType;

    @Column(name = "target_id", nullable = false, length = 100)
    private String targetId;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "outcome", nullable = false, length = 20)
    private String outcome;

    // Keep William's String-based API. PostgreSQL needs the parameter cast to jsonb;
    // the service validates that the supplied JSON is an object before saving.
    @ColumnTransformer(write = "CAST(? AS jsonb)")
    @Column(name = "details_json", columnDefinition = "jsonb")
    private String detailsJson;

    protected AuditEntry() { } // JPA

    public AuditEntry(Long actorUserId, String actorNameAtTime, String action,
                      String targetType, String targetId, OffsetDateTime occurredAt,
                      String outcome, String detailsJson) {
        this.actorUserId = actorUserId;
        this.actorNameAtTime = actorNameAtTime;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.occurredAt = occurredAt != null ? occurredAt : OffsetDateTime.now(ZoneOffset.UTC);
        this.outcome = outcome;
        this.detailsJson = detailsJson;
    }

    public AuditEntry(Long actorUserId, String actorNameAtTime, String action,
                      String targetType, String targetId, String outcome, String detailsJson) {
        this(actorUserId, actorNameAtTime, action, targetType, targetId, null, outcome, detailsJson);
    }

    public Long getAuditId() { return auditId; }
    public Long getActorUserId() { return actorUserId; }
    public String getActorNameAtTime() { return actorNameAtTime; }
    public String getAction() { return action; }
    public String getTargetType() { return targetType; }
    public String getTargetId() { return targetId; }
    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public String getOutcome() { return outcome; }
    public String getDetailsJson() { return detailsJson; }
}
