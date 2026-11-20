package edu.shsu.minisiem.investigation;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Read-only event explorer. No ingestion or detection rules run during a search. */
@Service
public class EventQueryService {
    private final JdbcTemplate jdbc;

    public EventQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Filters(int page, int size, OffsetDateTime from, OffsetDateTime to,
                          Long sourceId, Long batchId, String category, String eventType,
                          String outcome, String accountKey, String host, String sourceIp,
                          String destinationIp, String domain, String timeQuality,
                          String severity, Long alertId, String q) { }

    public record EventSummary(long eventId, long batchId, long sourceId, String sourceName,
                               OffsetDateTime occurredAt, String timeQuality, OffsetDateTime receivedAt,
                               String category, String eventType, String outcome, String accountKey,
                               String host, String sourceIp, String destinationIp,
                               Integer destinationPort, String domain, long alertCount) { }

    public record EventPage(List<EventSummary> content, int page, int size, long totalElements) { }

    public record FilterOptions(List<String> categories, List<String> outcomes, List<String> eventTypes) { }

    public record ContextAtImport(long revisionId, String status, String department,
                                  boolean privileged, OffsetDateTime effectiveAt) { }

    public record AlertLink(long alertId, String ruleId, String severity,
                            String status, String reason) { }

    // rawJson is kept separate on purpose: it is the ORIGINAL source record, not
    // another set of normalized fields. That distinction matters for investigations.
    public record EventDetail(EventSummary event, String baseDomain, String fingerprint,
                              String rawJson, ContextAtImport contextAtImport,
                              List<AlertLink> alerts) { }

    private static final String FIELDS = """
            SELECT e.event_id, e.batch_id, e.source_id, s.name AS source_name,
                   e.occurred_at, e.time_quality, e.received_at, e.category,
                   e.event_type, e.outcome, e.account_key, e.host,
                   host(e.src_ip) AS source_ip, host(e.dst_ip) AS destination_ip,
                   e.dst_port, e.domain,
                   (SELECT count(*) FROM alert_event ae WHERE ae.event_id=e.event_id) AS alert_count
              FROM event e JOIN source s ON s.source_id=e.source_id
            """;

    @Transactional(readOnly = true)
    public EventPage search(Filters filters) {
        if (filters.page() < 0 || filters.page() > 100_000 || filters.size() < 1 || filters.size() > 100) {
            bad("Use page >= 0 and size between 1 and 100");
        }
        if (filters.from() != null && filters.to() != null && filters.from().isAfter(filters.to())) {
            bad("from must not be after to");
        }
        if (filters.sourceId() != null && filters.sourceId() < 1) bad("Invalid sourceId");
        if (filters.batchId() != null && filters.batchId() < 1) bad("Invalid batchId");
        if (filters.alertId() != null && filters.alertId() < 1) bad("Invalid alertId");

        // Build the query from fixed filter fragments. User values are kept separate and passed into the SQL placeholders!!!!!!!!!
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        if (filters.from() != null) add(where, args, "e.occurred_at >= ?", filters.from());
        if (filters.to() != null) add(where, args, "e.occurred_at <= ?", filters.to());
        if (filters.sourceId() != null) add(where, args, "e.source_id = ?", filters.sourceId());
        if (filters.batchId() != null) add(where, args, "e.batch_id = ?", filters.batchId());
        exact(where, args, "e.category", filters.category(), "category", 50);
        exact(where, args, "e.event_type", filters.eventType(), "eventType", 100);
        exact(where, args, "e.outcome", filters.outcome(), "outcome", 50);
        exact(where, args, "e.account_key", filters.accountKey(), "accountKey", 150);
        exact(where, args, "e.host", filters.host(), "host", 255);
        exact(where, args, "e.domain", filters.domain(), "domain", 255);
        String quality = text(filters.timeQuality(), "timeQuality", 15);
        if (quality != null) {
            if (!Set.of("ORIGINAL", "SUBSTITUTED", "UNKNOWN").contains(quality)) bad("Invalid timeQuality");
            add(where, args, "e.time_quality = ?", quality);
        }
        String sourceIp = ip(filters.sourceIp(), "sourceIp");
        if (sourceIp != null) add(where, args, "e.src_ip = CAST(? AS inet)", sourceIp);
        String destinationIp = ip(filters.destinationIp(), "destinationIp");
        if (destinationIp != null) add(where, args, "e.dst_ip = CAST(? AS inet)", destinationIp);

        // Severity belongs to alerts!! Find events linked to a alert with that severity without adding duplicate event rows
        String severity = text(filters.severity(), "severity", 10);
        if (severity != null) {
            if (!Set.of("LOW", "MEDIUM", "HIGH", "CRITICAL").contains(severity)) bad("Invalid severity");
            add(where, args, "EXISTS (SELECT 1 FROM alert_event ae JOIN alert a ON a.alert_id=ae.alert_id "
                    + "WHERE ae.event_id=e.event_id AND a.severity=?)", severity);
        }
        if (filters.alertId() != null) {
            add(where, args, "EXISTS (SELECT 1 FROM alert_event ae "
                    + "WHERE ae.event_id=e.event_id AND ae.alert_id=?)", filters.alertId());
        }
        // Search across event and source fields
        String contains = SearchKeyword.containsPattern(filters.q());
        if (contains != null) {
            where.append(" AND (e.account_key ILIKE ? ESCAPE '!' OR e.host ILIKE ? ESCAPE '!'"
                    + " OR e.domain ILIKE ? ESCAPE '!' OR e.event_type ILIKE ? ESCAPE '!'"
                    + " OR e.outcome ILIKE ? ESCAPE '!' OR s.name ILIKE ? ESCAPE '!'"
                    + " OR host(e.src_ip) ILIKE ? ESCAPE '!')");
            for (int i = 0; i < 7; i++) args.add(contains);
        }

        String joined = " FROM event e JOIN source s ON s.source_id=e.source_id";
        Long count = jdbc.queryForObject("SELECT count(*)" + joined + where, Long.class, args.toArray());
        // bark bark: small pages only, no sending 100k logs to somebody's browser in one go.
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(filters.size());
        pageArgs.add((long) filters.page() * filters.size());
        // Unknown timestamps have no imaginary occurredAt, and naturally sort last.
        // event_id makes paging deterministic when multiple logs share the same time.
        List<EventSummary> content = jdbc.query(FIELDS + where + """
                 ORDER BY e.occurred_at DESC NULLS LAST, e.event_id DESC LIMIT ? OFFSET ?
                """, (rs, row) -> summary(rs), pageArgs.toArray());
        return new EventPage(content, filters.page(), filters.size(), count == null ? 0 : count);
    }

    @Transactional(readOnly = true)
    // Read distinct values for the event filter menus
    public FilterOptions filterOptions() {
        return new FilterOptions(
                jdbc.queryForList("SELECT DISTINCT category FROM event ORDER BY category", String.class),
                jdbc.queryForList("SELECT DISTINCT outcome FROM event ORDER BY outcome", String.class),
                jdbc.queryForList("SELECT DISTINCT event_type FROM event ORDER BY event_type", String.class));
    }

    @Transactional(readOnly = true)
    public EventDetail detail(long id) {
        if (id < 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Event not found");
        List<EventSummary> found = jdbc.query(FIELDS + " WHERE e.event_id=?",
                (rs, row) -> summary(rs), id);
        if (found.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Event not found");

        // Load the original log and the account revision linked at import time.
        // The detail screen can show them alongside the normalized fields :D
        List<Extra> extras = jdbc.query("""
                SELECT e.base_domain, e.fingerprint, e.raw_json::text AS raw_json,
                       r.revision_id, r.status AS context_status, r.department,
                       r.privileged, r.effective_at
                  FROM event e LEFT JOIN account_context_revision r
                    ON r.revision_id=e.context_revision_id WHERE e.event_id=?
                """, (rs, row) -> {
                    Long revision = (Long) rs.getObject("revision_id");
                    ContextAtImport context = revision == null ? null : new ContextAtImport(
                            revision, rs.getString("context_status"), rs.getString("department"),
                            rs.getBoolean("privileged"), rs.getObject("effective_at", OffsetDateTime.class));
                    return new Extra(rs.getString("base_domain"), rs.getString("fingerprint"),
                            rs.getString("raw_json"), context);
                }, id);
        List<AlertLink> alerts = jdbc.query("""
                SELECT a.alert_id, a.rule_id, a.severity, a.status, a.reason
                  FROM alert_event ae JOIN alert a ON a.alert_id=ae.alert_id
                 WHERE ae.event_id=? ORDER BY a.created_at DESC, a.alert_id DESC
                """, (rs, row) -> new AlertLink(rs.getLong("alert_id"), rs.getString("rule_id"),
                rs.getString("severity"), rs.getString("status"), rs.getString("reason")), id);
        Extra extra = extras.getFirst();
        return new EventDetail(found.getFirst(), extra.baseDomain(), extra.fingerprint(),
                extra.rawJson(), extra.context(), alerts);
    }

    private static EventSummary summary(ResultSet rs) throws SQLException {
        return new EventSummary(rs.getLong("event_id"), rs.getLong("batch_id"), rs.getLong("source_id"),
                rs.getString("source_name"), rs.getObject("occurred_at", OffsetDateTime.class),
                rs.getString("time_quality"), rs.getObject("received_at", OffsetDateTime.class),
                rs.getString("category"), rs.getString("event_type"), rs.getString("outcome"),
                rs.getString("account_key"), rs.getString("host"), rs.getString("source_ip"),
                rs.getString("destination_ip"), (Integer) rs.getObject("dst_port"),
                rs.getString("domain"), rs.getLong("alert_count"));
    }

    private static void add(StringBuilder where, List<Object> args, String sql, Object value) {
        where.append(" AND ").append(sql);
        args.add(value);
    }

    private static void exact(StringBuilder where, List<Object> args, String column,
                              String value, String label, int max) {
        String clean = text(value, label, max);
        if (clean != null) add(where, args, column + " = ?", clean);
    }

    private static String text(String value, String field, int max) {
        if (value == null || value.isBlank()) return null;
        String clean = value.strip();
        if (clean.length() > max || clean.chars().anyMatch(Character::isISOControl)) {
            bad("Invalid " + field + " filter");
        }
        return clean;
    }

    private static String ip(String value, String field) {
        String clean = text(value, field, 45);
        if (clean == null) return null;
        if (clean.indexOf(':') == -1) {
            String[] parts = clean.split("\\.", -1);
            if (parts.length != 4) bad("Invalid " + field + " address");
            for (String part : parts) {
                if (!part.matches("[0-9]{1,3}") || Integer.parseInt(part) > 255) {
                    bad("Invalid " + field + " address");
                }
            }
        } else if (!clean.matches("[0-9a-fA-F:.]+")) {
            bad("Invalid " + field + " address");
        }
        try {
            // This only receives numeric addresses. We never resolve hostnames from user input.
            InetAddress.getByName(clean);
        } catch (UnknownHostException error) {
            bad("Invalid " + field + " address");
        }
        return clean;
    }

    private static void bad(String message) {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private record Extra(String baseDomain, String fingerprint, String rawJson,
                         ContextAtImport context) { }
}
