package edu.shsu.minisiem.administration;

import java.time.OffsetDateTime;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Admin-only deletion of old received events and the alerts based on them. */
@Service
public class RetentionService {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public RetentionService(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public record Preview(OffsetDateTime before, long events, long alerts, long incidentsAffected) { }
    public record PurgeRequest(OffsetDateTime before, long expectedEvents, long expectedAlerts,
                               long expectedIncidents, String confirmation) { }
    public record PurgeResult(OffsetDateTime before, long eventsDeleted, long alertsDeleted,
                              long incidentsNoted, long auditId) { }

    public Preview preview(OffsetDateTime before) {
        validateDate(before);
        return new Preview(before,
                count("SELECT count(*) FROM event WHERE received_at < ?", before),
                count("""
                        SELECT count(DISTINCT ae.alert_id)
                        FROM alert_event ae JOIN event e ON e.event_id = ae.event_id
                        WHERE e.received_at < ?
                        """, before),
                count("""
                        SELECT count(DISTINCT ia.incident_id)
                        FROM incident_alert ia
                        JOIN alert_event ae ON ae.alert_id = ia.alert_id
                        JOIN event e ON e.event_id = ae.event_id
                        WHERE e.received_at < ?
                        """, before));
    }

    /** All deletions, incident notices, and the SUCCESS audit commit or roll back together. */
    @Transactional
    public PurgeResult purge(PurgeRequest request, long actorId, String actorName) {
        if (request == null) bad("A preview and confirmation are required");
        validateDate(request.before());
        if (!"PURGE".equals(request.confirmation()) || request.expectedEvents() < 1
                || request.expectedAlerts() < 0 || request.expectedIncidents() < 0) {
            bad("Preview first, then send the exact counts and confirmation PURGE");
        }

        // Prevent imports / case updates from changing our target while we delete it.
        // This is an explicit short maintenance action; dont run it during a giant import!!
        jdbc.execute("""
                LOCK TABLE event, alert, alert_event, incident_alert, incident_note
                IN SHARE ROW EXCLUSIVE MODE
                """);
        // recheck the counts after locking the tables. If anything changed since the admin saw the preview, make them review the new counts first :D
        Preview actual = preview(request.before());
        if (actual.events() != request.expectedEvents()
                || actual.alerts() != request.expectedAlerts()
                || actual.incidentsAffected() != request.expectedIncidents()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Retention counts changed since preview. Preview again before deleting anything");
        }

        // We need the alert IDs after deleting their evidence links. A temporary table
        // is simpler than shuffling thousands of IDs through Java (fixed a bug here!).
        jdbc.execute("""
                CREATE TEMP TABLE IF NOT EXISTS siem_retention_alerts
                (alert_id bigint PRIMARY KEY) ON COMMIT DROP
                """);
        jdbc.execute("TRUNCATE TABLE siem_retention_alerts");
        jdbc.update("""
                INSERT INTO siem_retention_alerts(alert_id)
                SELECT DISTINCT ae.alert_id FROM alert_event ae
                JOIN event e ON e.event_id = ae.event_id WHERE e.received_at < ?
                """, request.before());

        // Keep the investigation itself and its original notes. This extra note explains
        // why its old linked alerts are no longer visible after retention.
        jdbc.update("""
                INSERT INTO incident_note(incident_id, author_id, body)
                SELECT ia.incident_id, ?,
                       'Retention purge before ' || ? || ': removed ' || count(*)::text
                       || ' linked alert(s). See admin audit history for details.'
                FROM incident_alert ia
                JOIN siem_retention_alerts a ON a.alert_id = ia.alert_id
                GROUP BY ia.incident_id
                """, actorId, request.before().toString());

        jdbc.update("DELETE FROM incident_alert WHERE alert_id IN (SELECT alert_id FROM siem_retention_alerts)");
        jdbc.update("DELETE FROM alert_event WHERE alert_id IN (SELECT alert_id FROM siem_retention_alerts)");
        int alertsDeleted = jdbc.update("DELETE FROM alert WHERE alert_id IN (SELECT alert_id FROM siem_retention_alerts)");
        int eventsDeleted = jdbc.update("DELETE FROM event WHERE received_at < ?", request.before());
        if (alertsDeleted != actual.alerts() || eventsDeleted != actual.events()) {
            throw new IllegalStateException("Retention counts changed during deletion; rolling back");
        }

        // Important: write the audit INSIDE the purge transaction. A separate audit
        // transaction would not be able to see a rollback if anything fails here.
        String details = json.writeValueAsString(Map.of(
                "beforeReceivedAt", request.before().toString(),
                "eventsDeleted", eventsDeleted, "alertsDeleted", alertsDeleted,
                "incidentsNoted", actual.incidentsAffected(),
                "policy", "Delete affected alerts; keep incidents with a retention note"));
        Long auditId = jdbc.queryForObject("""
                INSERT INTO audit_entry(actor_user_id, actor_name_at_time, action,
                                        target_type, target_id, outcome, details_json)
                VALUES (?, ?, 'RETENTION_PURGE', 'EVENT', ?, 'SUCCESS', CAST(? AS jsonb))
                RETURNING audit_id
                """, Long.class, actorId, actorName, request.before().toString(), details);
        return new PurgeResult(request.before(), eventsDeleted, alertsDeleted,
                actual.incidentsAffected(), auditId);
    }

    private long count(String sql, OffsetDateTime before) {
        return jdbc.queryForObject(sql, Long.class, before);
    }

    private static void validateDate(OffsetDateTime before) {
        if (before == null || !before.isBefore(OffsetDateTime.now())) {
            bad("Choose a valid received-before timestamp in the past");
        }
    }

    private static void bad(String message) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
