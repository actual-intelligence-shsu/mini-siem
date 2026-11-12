//Audit Entry Table

package edu.shsu.minisiem.administration.model;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "audit_entry")
public class AuditEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private long auditId;

    @Column(name = "actor_user_id")
    private long actorUserId;

    @Column(name = "actor_name_at_time", nullable = false)
    private String actorNameAtTime;

    @Column(name = "action", nullable = false)
    private String action;

    @Column(name = "target_type")
    private String targetType;

    @Column(name= "target_Id")
    private String targetId;

    @Column(name = "occurred_at", nullable = false)
    private OffsetDateTime occurredAt;

    @Column(name = "outcome", nullable = false)
    private String outcome;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details_json", columnDefinition = "jsonb")
    private String detailsJson;

    // Default no-args constructor required by JPA
    public AuditEntry() {}

    // 7-argument constructor (called by AuditService)
    public AuditEntry(long actorUserId, String actorNameAtTime, String action, String targetType, String targetId, OffsetDateTime occurredAt, String outcome, String detailsJson) {
        this.actorUserId = actorUserId;
        this.actorNameAtTime = actorNameAtTime;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.occurredAt = occurredAt != null ? occurredAt : OffsetDateTime.now();
        this.outcome = outcome;
        this.detailsJson = detailsJson;
    }

    // 6-argument alternative constructor
    public AuditEntry(long actorUserId, String actorNameAtTime, String action,
                      String targetType, String targetId, String outcome, String detailsJson) {
        this.actorUserId = actorUserId;
        this.actorNameAtTime = actorNameAtTime;
        this.action = action;
        this.targetType = targetType;
        this.targetId = targetId;
        this.occurredAt = OffsetDateTime.now();
        this.outcome = outcome;
        this.detailsJson = detailsJson;
    }

    public long getAuditId() { return auditId; }
    public long getActorUserId() { return actorUserId; }
    public String getActorNameAtTime() { return actorNameAtTime; }
    public String getAction() { return action; }
    public String getTargetType() { return targetType; }
    public String getTargetId() {return targetId; }
    public OffsetDateTime getOccurredAt() { return occurredAt; }
    public String getOutcome() { return outcome; }
    public String getDetailsJson() { return detailsJson; }
}
