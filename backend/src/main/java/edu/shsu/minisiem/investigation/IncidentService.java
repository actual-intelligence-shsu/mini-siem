package edu.shsu.minisiem.investigation;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Incident cases and investigation notes. The existing database tables do the heavy lifting. */
@Service
public class IncidentService {
    private static final Set<String> SEVERITIES = Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL");
    private static final Set<String> STATUSES = Set.of("OPEN", "INVESTIGATING", "CONTAINED_MONITORED", "CLOSED");
    private static final String ELIGIBLE_OWNER = "active AND role IN ('ADMIN', 'ANALYST')";

    private final JdbcTemplate jdbc;

    public IncidentService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record Create(String title, String description, String severity,
                         Long ownerId, List<Long> alertIds, String status,
                         String resolutionSummary, List<String> notes) {
        public Create(String title, String description, String severity, Long ownerId, List<Long> alertIds) {
            this(title, description, severity, ownerId, alertIds, null, null, null);
        }
    }
    public record Edit(Integer rowVersion, String title, String description, String severity,
                       String status, Long ownerId, Boolean clearOwner, String resolutionSummary, List<Long> alertIds) {
        public Edit(Integer rowVersion, String title, String description, String severity,
                    String status, Long ownerId, Boolean clearOwner, String resolutionSummary) {
            this(rowVersion, title, description, severity, status, ownerId, clearOwner, resolutionSummary, null);
        }
    }
    public record LinkAlerts(Integer rowVersion, List<Long> alertIds) { }
    public record NewNote(String body) { }
    public record Assignee(long userId, String username, String role) { }
    public record Summary(long incidentId, String title, String severity, String status,
                          Long ownerId, String ownerUsername, long createdBy,
                          OffsetDateTime createdAt, OffsetDateTime updatedAt,
                          int rowVersion, long alertCount) { }
    public record Page(List<Summary> content, int page, int size, long totalElements) { }
    public record AlertLink(long alertId, String ruleId, String severity, String status,
                            String entityKey, String reason, List<Long> eventIds) { }
    public record Note(long noteId, long authorId, String authorUsername,
                       OffsetDateTime createdAt, String body) { }
    public record Detail(Summary incident, String description, String resolutionSummary, String createdByUsername,
                         List<AlertLink> alerts, List<Note> notes) { }
    private record DetailFields(String description, String resolutionSummary, String createdByUsername) { }
    private record AlertColumns(long alertId, String ruleId, String severity,
                                String status, String entityKey, String reason) { }

    private static final String FROM_WITH_OWNER = """
              FROM incident i LEFT JOIN app_user u ON u.user_id=i.owner_id
            """;
    private static final String SELECT = """
            SELECT i.*, u.username AS owner_username,
                   (SELECT count(*) FROM incident_alert ia WHERE ia.incident_id=i.incident_id) AS alert_count
            """ + FROM_WITH_OWNER;

    // Only return the fields needed to choose an eligible incident owner.
    @Transactional(readOnly = true)
    public List<Assignee> assignees() {
        return jdbc.query("SELECT user_id, username, role FROM app_user WHERE " + ELIGIBLE_OWNER
                        + " ORDER BY lower(username), user_id",
                (rs, row) -> new Assignee(rs.getLong("user_id"), rs.getString("username"), rs.getString("role")));
    }

    @Transactional(readOnly = true)
    public Page list(int page, int size, String status, String severity, Long ownerId) {
        return list(page, size, status, severity, ownerId, null);
    }

    @Transactional(readOnly = true)
    public Page list(int page, int size, String status, String severity, Long ownerId, String q) {
        if (page < 0 || page > 100_000 || size < 1 || size > 100) bad("Page must be >= 0 and size must be 1-100");
        if (status != null && !status.isBlank()) choice(status, STATUSES, "status");
        if (severity != null && !severity.isBlank()) choice(severity, SEVERITIES, "severity");
        if (ownerId != null && ownerId < 1) bad("ownerId must be positive");
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) { where.append(" AND i.status=?"); args.add(status); }
        if (severity != null && !severity.isBlank()) { where.append(" AND i.severity=?"); args.add(severity); }
        if (ownerId != null) { where.append(" AND i.owner_id=?"); args.add(ownerId); }
        // Apply keyword matching before the count and page queries
        String contains = SearchKeyword.containsPattern(q);
        if (contains != null) {
            where.append("""
                     AND (('INC-' || lpad(i.incident_id::text, greatest(3, length(i.incident_id::text)), '0')) ILIKE ? ESCAPE '!'
                          OR i.title ILIKE ? ESCAPE '!'
                          OR coalesce(u.username, 'Unassigned') ILIKE ? ESCAPE '!')
                    """);
            args.addAll(List.of(contains, contains, contains));
        }
        Long total = jdbc.queryForObject("SELECT count(*) " + FROM_WITH_OWNER + where,
                Long.class, args.toArray());
        args.add(size);
        args.add((long) page * size);
        List<Summary> items = jdbc.query(SELECT + where +
                " ORDER BY i.updated_at DESC, i.incident_id DESC LIMIT ? OFFSET ?", this::map, args.toArray());
        return new Page(items, page, size, total == null ? 0 : total);
    }

    @Transactional(readOnly = true)
    public Detail get(long id) {
        Summary incident = find(id);
        // Load the incident description, resolution, and creator
        DetailFields fields = jdbc.queryForObject("""
                SELECT i.description, i.resolution, u.username AS created_by_username
                  FROM incident i JOIN app_user u ON u.user_id=i.created_by
                 WHERE i.incident_id=?
                """, (rs, row) -> new DetailFields(rs.getString("description"), rs.getString("resolution"),
                rs.getString("created_by_username")), id);
        List<AlertLink> alerts = new ArrayList<>();
        List<AlertColumns> linked = jdbc.query("""
                SELECT a.alert_id, a.rule_id, a.severity, a.status, a.entity_key, a.reason
                  FROM incident_alert ia JOIN alert a ON a.alert_id=ia.alert_id
                 WHERE ia.incident_id=? ORDER BY a.alert_id
                """, (rs, row) -> new AlertColumns(rs.getLong("alert_id"), rs.getString("rule_id"),
                rs.getString("severity"), rs.getString("status"), rs.getString("entity_key"),
                rs.getString("reason")), id);
        for (AlertColumns alert : linked) {
            List<Long> events = jdbc.query("""
                    SELECT event_id FROM alert_event WHERE alert_id=? ORDER BY event_id
                    """, (rs, row) -> rs.getLong("event_id"), alert.alertId());
            alerts.add(new AlertLink(alert.alertId(), alert.ruleId(), alert.severity(),
                    alert.status(), alert.entityKey(), alert.reason(), events));
        }
        List<Note> notes = jdbc.query("""
                SELECT n.note_id, n.author_id, u.username AS author_username, n.created_at, n.body
                  FROM incident_note n JOIN app_user u ON u.user_id=n.author_id
                 WHERE n.incident_id=? ORDER BY n.created_at, n.note_id
                """, (rs, row) -> new Note(rs.getLong("note_id"), rs.getLong("author_id"),
                rs.getString("author_username"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getString("body")), id);
        return new Detail(incident, fields.description(), fields.resolutionSummary(),
                fields.createdByUsername(), alerts, notes);
    }

    // Persist the incident, alert links, and initial notes in one transaction.
    @Transactional
    public Detail create(Create input, long actorId) {
        if (input == null) bad("Provide incident details");
        String title = text(input.title(), "title", 200, true);
        String description = text(input.description(), "description", 4000, false);
        choice(input.severity(), SEVERITIES, "severity");
        String status = input.status() == null ? "OPEN" : input.status();
        choice(status, STATUSES, "status");
        String resolution = null;
        if ("CLOSED".equals(status)) {
            resolution = text(input.resolutionSummary(), "resolutionSummary", 4000, true);
        } else if (input.resolutionSummary() != null) {
            bad("A resolution summary belongs to a closed incident");
        }
        checkOwner(input.ownerId());
        List<Long> alerts = checkedIds(input.alertIds());
        List<String> notes = input.notes() == null ? List.of() : input.notes().stream()
                .map(note -> text(note, "note", 4000, true)).toList();
        Long id = jdbc.queryForObject("""
                INSERT INTO incident(title,description,severity,owner_id,created_by,status,resolution)
                VALUES (?,?,?,?,?,?,?) RETURNING incident_id
                """, Long.class, title, description, input.severity(), input.ownerId(), actorId, status, resolution);
        // Lock our incident before any alert, and always visit alerts in ID order.
        lockAlerts(alerts);
        for (long alertId : alerts) {
            jdbc.update("INSERT INTO incident_alert(incident_id,alert_id) VALUES (?,?)", id, alertId);
        }
        for (String note : notes) {
            insertNote(id, actorId, note);
        }
        return get(id);
    }

    // Save field changes and new alert links under the same incident version.
    @Transactional
    public Detail edit(long id, Edit input) {
        if (input == null) bad("Provide an incident update");
        checkVersion(input.rowVersion());
        // Compare the version after taking the lock so another edit cannot slip in between the check and the update
        Summary before = lockIncident(id);
        if (before.rowVersion() != input.rowVersion()) stale();
        if (input.title() == null && input.description() == null && input.severity() == null
                && input.status() == null && input.ownerId() == null
                && !Boolean.TRUE.equals(input.clearOwner()) && input.resolutionSummary() == null
                && input.alertIds() == null) {
            bad("Choose at least one field to update");
        }
        if (Boolean.TRUE.equals(input.clearOwner()) && input.ownerId() != null) {
            bad("Use ownerId or clearOwner, not both");
        }
        String title = input.title() == null ? before.title() : text(input.title(), "title", 200, true);
        String severity = input.severity() == null ? before.severity() : input.severity();
        String status = input.status() == null ? before.status() : input.status();
        choice(severity, SEVERITIES, "severity");
        choice(status, STATUSES, "status");
        Long owner = Boolean.TRUE.equals(input.clearOwner()) ? null
                : input.ownerId() == null ? before.ownerId() : input.ownerId();
        // A formerly assigned user can become inactive. Allow case updates anyway,
        // but don't let somebody assign a NEW case owner who is inactive.
        if (input.ownerId() != null) checkOwner(input.ownerId());
        String description = input.description() == null
                ? jdbc.queryForObject("SELECT description FROM incident WHERE incident_id=?", String.class, id)
                : text(input.description(), "description", 4000, false);
        String resolution = jdbc.queryForObject("SELECT resolution FROM incident WHERE incident_id=?", String.class, id);
        if ("CLOSED".equals(status)) {
            if (input.resolutionSummary() != null) {
                resolution = text(input.resolutionSummary(), "resolutionSummary", 4000, true);
            }
            if (resolution == null || resolution.isBlank()) bad("Closing an incident requires a resolution summary");
        } else {
            if (input.resolutionSummary() != null) bad("A resolution summary belongs to a closed incident");
            // If a closed case is reopened, its old close reason must not look current.
            resolution = null;
        }
        if (input.alertIds() != null) {
            insertAlertLinks(id, checkedIds(input.alertIds()));
        }
        int changed = jdbc.update("""
                UPDATE incident SET title=?, description=?, severity=?, status=?, owner_id=?,
                    resolution=?, updated_at=CURRENT_TIMESTAMP, row_version=row_version+1
                 WHERE incident_id=? AND row_version=?
                """, title, description, severity, status, owner, resolution, id, input.rowVersion());
        if (changed == 0) stale();
        return get(id);
    }

    @Transactional
    public Detail linkAlerts(long id, LinkAlerts input) {
        if (input == null) bad("Provide alert IDs and rowVersion");
        checkVersion(input.rowVersion());
        List<Long> alertIds = checkedIds(input.alertIds());
        Summary incident = lockIncident(id);
        if (incident.rowVersion() != input.rowVersion()) stale();
        int inserted = insertAlertLinks(id, alertIds);
        if (inserted > 0) {
            jdbc.update("""
                    UPDATE incident SET row_version=row_version+1, updated_at=CURRENT_TIMESTAMP
                     WHERE incident_id=?
                    """, id);
        }
        return get(id);
    }

    private int insertAlertLinks(long id, List<Long> alertIds) {
        lockAlerts(alertIds);
        int inserted = 0;
        for (long alertId : alertIds) {
            inserted += jdbc.update("""
                    INSERT INTO incident_alert(incident_id,alert_id) VALUES (?,?)
                    ON CONFLICT DO NOTHING
                    """, id, alertId);
        }
        return inserted;
    }

    @Transactional
    public Detail addNote(long id, NewNote input, long actorId) {
        if (input == null) bad("Provide a note");
        String body = text(input.body(), "body", 4000, true);
        lockIncident(id); // notes are append-only; serialize the parent timestamp/version update
        insertNote(id, actorId, body);
        jdbc.update("""
                UPDATE incident SET row_version=row_version+1, updated_at=CURRENT_TIMESTAMP
                 WHERE incident_id=?
                """, id);
        return get(id);
    }

    private void insertNote(long id, long actorId, String body) {
        jdbc.update("INSERT INTO incident_note(incident_id,author_id,body) VALUES (?,?,?)", id, actorId, body);
    }

    private Summary find(long id) {
        return jdbc.query(SELECT + " WHERE i.incident_id=?", this::map, id).stream()
                .findFirst().orElseThrow(() -> missing("Incident"));
    }

    private Summary lockIncident(long id) {
        // FOR UPDATE on incident alone keeps the global Incident -> Alert order.
        List<Long> ids = jdbc.query("SELECT incident_id FROM incident WHERE incident_id=? FOR UPDATE",
                (rs, row) -> rs.getLong("incident_id"), id);
        if (ids.isEmpty()) throw missing("Incident");
        return find(id);
    }

    private void lockAlerts(List<Long> ids) {
        for (long id : ids) {
            if (jdbc.query("SELECT alert_id FROM alert WHERE alert_id=? FOR UPDATE",
                    (rs, row) -> rs.getLong(1), id).isEmpty()) {
                throw missing("Alert " + id);
            }
        }
    }

    // Remove repeated IDs and sort them so concurrent requests lock alerts in the same order, reducing the chance of a evil database deadlock!
    private List<Long> checkedIds(List<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > 100) {
            bad("Choose between 1 and 100 alert IDs");
        }
        LinkedHashSet<Long> unique = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id == null || id < 1) bad("Alert IDs must be positive");
            unique.add(id);
        }
        return unique.stream().sorted().toList();
    }

    private void checkOwner(Long ownerId) {
        if (ownerId == null) return; // unassigned is allowed
        if (ownerId < 1) bad("ownerId must be positive");
        Boolean available = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM app_user WHERE user_id=? AND " + ELIGIBLE_OWNER + ")",
                Boolean.class, ownerId);
        if (!Boolean.TRUE.equals(available)) bad("Owner must be an active Analyst or Admin");
    }

    private Summary map(ResultSet rs, int ignored) throws SQLException {
        return new Summary(rs.getLong("incident_id"), rs.getString("title"),
                rs.getString("severity"), rs.getString("status"),
                (Long) rs.getObject("owner_id"), rs.getString("owner_username"),
                rs.getLong("created_by"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class), rs.getInt("row_version"),
                rs.getLong("alert_count"));
    }

    private static String text(String raw, String field, int max, boolean required) {
        if (raw == null || raw.isBlank()) {
            if (required) bad(field + " is required");
            return null;
        }
        String value = raw.strip();
        if (value.length() > max || value.chars().anyMatch(c -> c == 0 || (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t'))) {
            bad(field + " is too long or contains invalid characters");
        }
        return value;
    }

    private static void choice(String value, Set<String> allowed, String field) {
        if (value == null || !allowed.contains(value)) bad("Invalid " + field);
    }

    private static void checkVersion(Integer version) {
        if (version == null || version < 1) bad("A positive rowVersion is required");
    }

    private static ResponseStatusException missing(String name) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, name + " not found");
    }

    private static void stale() {
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "This incident changed since it was opened; refresh and try again");
    }

    private static void bad(String message) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
