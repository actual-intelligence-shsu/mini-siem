package edu.shsu.minisiem.detection;

import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import edu.shsu.minisiem.investigation.SearchKeyword;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Frontend-ready alert queue, evidence detail and optimistic status changes. */
@RestController
@RequestMapping("/api/v1/alerts")
public class AlertController {
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final JsonMapper json;

    public AlertController(JdbcTemplate jdbc, AuditService audit, JsonMapper json) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.json = json;
    }

    public record Summary(long alertId, String ruleId, String severity, String status,
                          String entityKey, String reason, OffsetDateTime createdAt,
                          int rowVersion) { }
    public record Queue(List<Summary> content, int page, int size, long totalElements) { }
    public record Overview(long totalAlerts, Map<String, Long> bySeverity,
                           Map<String, Long> byStatus, OffsetDateTime newestAlertAt,
                           List<String> ruleIds) { }
    public record Evidence(long eventId, long sourceId, String category, String eventType,
                           String outcome, String accountKey, OffsetDateTime occurredAt,
                           String host, String sourceIp, String destinationIp,
                           Integer destinationPort, String domain, String rawJson,
                           EvidenceContext contextAtImport) { }
    public record EvidenceContext(long revisionId, String status, String department, boolean privileged) { }
    public record IncidentLink(long incidentId, String title, String status) { }
    public record Detail(Summary alert, String dispositionReason, OffsetDateTime windowStart,
                         OffsetDateTime windowEnd, String metricsJson,
                         String settingsSnapshotJson, List<Evidence> evidence,
                         List<IncidentLink> incidents) { }
    public record StatusChange(String status, String dispositionReason, Integer rowVersion) { }

    private static final String SELECT = """
            SELECT alert_id, rule_id, severity, status, entity_key, reason, created_at,
                   row_version FROM alert
            """;

    @GetMapping
    public Queue queue(@RequestParam(defaultValue = "0") int page,
                       @RequestParam(defaultValue = "25") int size,
                       @RequestParam(required = false) String status,
                       @RequestParam(required = false) String severity,
                       @RequestParam(required = false) String ruleId,
                       @RequestParam(required = false) String entity,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
                       @RequestParam(required = false) String q,
                       @RequestParam(defaultValue = "newest") String sort) {
        if (page < 0 || size < 1 || size > 100 || page > 100_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid paging parameters");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid alert time range");
        }
        // Select the queue order with an alert ID tie-breaker
        String order = switch (sort) {
            case "newest" -> "created_at DESC, alert_id DESC";
            case "oldest" -> "created_at ASC, alert_id ASC";
            case "severity" -> """
                    CASE severity WHEN 'CRITICAL' THEN 4 WHEN 'HIGH' THEN 3
                        WHEN 'MEDIUM' THEN 2 ELSE 1 END DESC, created_at DESC, alert_id DESC
                    """;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid alert sort");
        };
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        if (status != null && !status.isBlank()) {
            requireChoice(status, SetValues.STATUSES, "status");
            where.append(" AND status=?"); args.add(status);
        }
        if (severity != null && !severity.isBlank()) {
            requireChoice(severity, SetValues.SEVERITIES, "severity");
            where.append(" AND severity=?"); args.add(severity);
        }
        if (ruleId != null && !ruleId.isBlank()) {
            where.append(" AND rule_id=?"); args.add(ruleId);
        }
        if (entity != null && !entity.isBlank()) {
            if (entity.length() > 255) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Entity filter too long");
            where.append(" AND entity_key=?"); args.add(entity);
        }
        if (from != null) { where.append(" AND created_at >= ?"); args.add(from); }
        if (to != null) { where.append(" AND created_at <= ?"); args.add(to); }
        // Apply keyword search before counting and paging
        String contains = SearchKeyword.containsPattern(q);
        if (contains != null) {
            where.append("""
                     AND (rule_id ILIKE ? ESCAPE '!' OR entity_key ILIKE ? ESCAPE '!'
                          OR reason ILIKE ? ESCAPE '!' OR alert_id::text LIKE ? ESCAPE '!'
                          OR ('ALT-' || lpad(alert_id::text, greatest(3, length(alert_id::text)), '0')) ILIKE ? ESCAPE '!')
                    """);
            for (int i = 0; i < 5; i++) args.add(contains);
        }
        Long total = jdbc.queryForObject("SELECT count(*) FROM alert" + where, Long.class, args.toArray());
        List<Object> paged = new ArrayList<>(args);
        paged.add(size);
        paged.add((long) page * size);
        List<Summary> content = jdbc.query(SELECT + where +
                        " ORDER BY " + order + " LIMIT ? OFFSET ?",
                (rs, index) -> summary(rs), paged.toArray());
        return new Queue(content, page, size, total == null ? 0 : total);
    }

    @GetMapping("/summary")
    public Overview summary() {
        Map<String, Long> severity = new LinkedHashMap<>();
        Map<String, Long> status = new LinkedHashMap<>();
        jdbc.query("SELECT severity, count(*) AS total FROM alert GROUP BY severity",
                rs -> { severity.put(rs.getString("severity"), rs.getLong("total")); });
        jdbc.query("SELECT status, count(*) AS total FROM alert GROUP BY status",
                rs -> { status.put(rs.getString("status"), rs.getLong("total")); });
        Long total = jdbc.queryForObject("SELECT count(*) FROM alert", Long.class);
        List<OffsetDateTime> latest = jdbc.query("SELECT max(created_at) AS newest FROM alert",
                (rs, row) -> rs.getObject("newest", OffsetDateTime.class));
        // Include rule IDs for the queue filter menu
        List<String> ruleIds = jdbc.queryForList("SELECT rule_id FROM rule ORDER BY rule_id", String.class);
        return new Overview(total == null ? 0 : total, severity, status, latest.getFirst(), ruleIds);
    }

    @GetMapping("/{id}")
    public Detail detail(@PathVariable long id) {
        List<Summary> found = jdbc.query(SELECT + " WHERE alert_id=?", (rs, row) -> summary(rs), id);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Alert not found");
        List<DetailColumns> details = jdbc.query("""
                SELECT disposition_reason, window_start, window_end, metrics_json::text AS metrics,
                       settings_snapshot::text AS settings FROM alert WHERE alert_id=?
                """, (rs, row) -> new DetailColumns(rs.getString("disposition_reason"),
                rs.getObject("window_start", OffsetDateTime.class),
                rs.getObject("window_end", OffsetDateTime.class), rs.getString("metrics"),
                rs.getString("settings")), id);
        // Use the account context captured with the event at import time.
        List<Evidence> evidence = jdbc.query("""
                SELECT e.event_id, e.source_id, e.category, e.event_type, e.outcome,
                       e.account_key, e.occurred_at, e.host, e.src_ip::text AS src_ip,
                       e.dst_ip::text AS dst_ip, e.dst_port, e.domain, e.raw_json::text AS raw_json,
                       r.revision_id, r.status AS context_status, r.department, r.privileged
                  FROM alert_event ae JOIN event e ON ae.event_id=e.event_id
                  LEFT JOIN account_context_revision r ON r.revision_id=e.context_revision_id
                 WHERE ae.alert_id=? ORDER BY e.occurred_at, e.event_id
                """, (rs, row) -> new Evidence(rs.getLong("event_id"), rs.getLong("source_id"),
                rs.getString("category"), rs.getString("event_type"), rs.getString("outcome"),
                rs.getString("account_key"), rs.getObject("occurred_at", OffsetDateTime.class),
                rs.getString("host"), rs.getString("src_ip"), rs.getString("dst_ip"),
                (Integer) rs.getObject("dst_port"), rs.getString("domain"), rs.getString("raw_json"),
                rs.getObject("revision_id") == null ? null : new EvidenceContext(
                        rs.getLong("revision_id"), rs.getString("context_status"),
                        rs.getString("department"), rs.getBoolean("privileged"))), id);
        List<IncidentLink> incidents = jdbc.query("""
                SELECT i.incident_id, i.title, i.status
                  FROM incident_alert ia JOIN incident i ON i.incident_id=ia.incident_id
                 WHERE ia.alert_id=? ORDER BY i.incident_id
                """, (rs, row) -> new IncidentLink(rs.getLong("incident_id"),
                rs.getString("title"), rs.getString("status")), id);
        DetailColumns d = details.getFirst();
        return new Detail(found.getFirst(), d.disposition(), d.start(), d.end(),
                d.metrics(), d.settings(), evidence, incidents);
    }

    @PatchMapping("/{id}/status")
    public Detail changeStatus(@PathVariable long id, @RequestBody StatusChange change,
                               @AuthenticationPrincipal UserPrincipal actor) {
        if (change == null || change.rowVersion() == null || change.rowVersion() < 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A positive rowVersion is required");
        }
        requireChoice(change.status(), SetValues.STATUSES, "status");
        String note = change.dispositionReason() == null ? null : change.dispositionReason().strip();
        if ("DISMISSED".equals(change.status()) && (note == null || note.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dismissal requires a reason");
        }
        if (note != null && note.length() > 2000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason must be 2000 characters or fewer");
        }
        //only update the version the analyst originally opened. if someone else has already changed the alert, return 409 instead of overwriting their work!
        Summary previous = detail(id).alert();
        int updated = jdbc.update("""
                UPDATE alert SET status=?, disposition_reason=CASE WHEN ?='DISMISSED'
                           THEN ? ELSE disposition_reason END, row_version=row_version+1
                 WHERE alert_id=? AND row_version=?
                """, change.status(), change.status(), note, id, change.rowVersion());
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "This alert changed since it was opened; refresh and try again");
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("previousStatus", previous.status());
        details.put("newStatus", change.status());
        if (note != null && !note.isEmpty()) details.put("reason", note);
        // William's audit service keeps a separate, immutable record of this change.
        audit.logAction(actor == null ? null : actor.userId(),
                actor == null ? "<unknown>" : actor.username(), "ALERT_DISPOSITION", "ALERT",
                Long.toString(id), null, "SUCCESS", json.writeValueAsString(details));
        return detail(id);
    }

    private static Summary summary(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Summary(rs.getLong("alert_id"), rs.getString("rule_id"),
                rs.getString("severity"), rs.getString("status"), rs.getString("entity_key"),
                rs.getString("reason"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getInt("row_version"));
    }

    private static void requireChoice(String value, java.util.Set<String> choices, String name) {
        if (value == null || !choices.contains(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid " + name);
        }
    }
    private record DetailColumns(String disposition, OffsetDateTime start, OffsetDateTime end,
                                 String metrics, String settings) { }
    private static final class SetValues {
        static final java.util.Set<String> STATUSES = java.util.Set.of("NEW", "IN_REVIEW", "ESCALATED", "RESOLVED", "DISMISSED");
        static final java.util.Set<String> SEVERITIES = java.util.Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    }
}
