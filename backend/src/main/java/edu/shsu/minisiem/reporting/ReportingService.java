package edu.shsu.minisiem.reporting;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Read-only dashboard queries and small CSV reports. No separate analytics database needed. */
@Service
public class ReportingService {
    private static final int EXPORT_LIMIT = 5_000;
    private final JdbcTemplate jdbc;

    public ReportingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Range(String period, OffsetDateTime from, OffsetDateTime to, int bucketMinutes) { }
    public record RecentAlert(long alertId, String ruleId, String severity, String status,
                              String entityKey, String reason, OffsetDateTime createdAt) { }
    public record TrendPoint(OffsetDateTime start, long events, long alerts, long incidents) { }
    public record Summary(String period, OffsetDateTime from, OffsetDateTime to,
                          OffsetDateTime lastRefreshedAt, long eventCount, long alertCount,
                          long incidentCount, Map<String, Long> openAlertsBySeverity,
                          Map<String, Long> alertsBySeverity, Map<String, Long> alertsByStatus,
                          Map<String, Long> incidentsByStatus, Map<String, Long> eventsByCategory,
                          Map<String, Long> alertsByCategory, Map<String, Long> incidentsByCategory,
                          Map<String, Long> alertsByRule, List<RecentAlert> recentHighAlerts,
                          List<TrendPoint> trend) { }

    /** Named ranges are convenient for the UI; a custom range needs both endpoints. */
    public Range range(String period, OffsetDateTime from, OffsetDateTime to) {
        if ((from == null) != (to == null)) {
            throw bad("Provide both from and to, or neither");
        }
        if (from != null) {
            if (!from.isBefore(to) || from.plusDays(366).isBefore(to)) {
                throw bad("Custom range must be greater than zero and at most 366 days");
            }
            long minutes = ChronoUnit.MINUTES.between(from, to);
            int bucket = minutes <= 60 ? 5 : minutes <= 2_880 ? 60 : 1_440;
            return new Range("custom", from.withOffsetSameInstant(ZoneOffset.UTC),
                    to.withOffsetSameInstant(ZoneOffset.UTC), bucket);
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        String requested = period == null ? "24h" : period;
        return switch (requested) {
            case "1h" -> new Range("1h", now.minusHours(1), now, 5);
            case "24h" -> new Range("24h", now.minusHours(24), now, 60);
            case "7d" -> new Range("7d", now.minusDays(7), now, 1_440);
            case "30d" -> new Range("30d", now.minusDays(30), now, 1_440);
            default -> throw bad("period must be 1h, 24h, 7d, or 30d");
        };
    }

    // Read all dashboard counts from the same view of the database, even if new events are being imported while the dashboard loads
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Summary summary(Range range) {
        OffsetDateTime refreshed = OffsetDateTime.now(ZoneOffset.UTC);
        // Unknown-time logs still count by received_at for reporting ONLY. Event search
        // keeps occurred_at null, because making up an event timestamp would be cursed.
        String eventTime = "COALESCE(occurred_at, received_at)";
        long events = count("event", eventTime, range);
        long alerts = count("alert", "created_at", range);
        long incidents = count("incident", "created_at", range);

        Map<String, Long> openSeverity = choices("LOW", "MEDIUM", "HIGH", "CRITICAL");
        Map<String, Long> severity = choices("LOW", "MEDIUM", "HIGH", "CRITICAL");
        Map<String, Long> alertStatus = choices("NEW", "IN_REVIEW", "ESCALATED", "RESOLVED", "DISMISSED");
        Map<String, Long> incidentStatus = choices("OPEN", "INVESTIGATING", "CONTAINED_MONITORED", "CLOSED");
        Map<String, Long> eventCategories = new LinkedHashMap<>();
        Map<String, Long> alertCategories = new LinkedHashMap<>();
        Map<String, Long> incidentCategories = new LinkedHashMap<>();
        Map<String, Long> rules = new LinkedHashMap<>();
        grouped("SELECT severity AS label, count(*) AS total FROM alert WHERE created_at >= ? AND created_at < ? GROUP BY severity",
                range, severity);
        grouped("SELECT severity AS label, count(*) AS total FROM alert WHERE created_at >= ? AND created_at < ? "
                + "AND status NOT IN ('RESOLVED','DISMISSED') GROUP BY severity", range, openSeverity);
        grouped("SELECT status AS label, count(*) AS total FROM alert WHERE created_at >= ? AND created_at < ? GROUP BY status",
                range, alertStatus);
        grouped("SELECT status AS label, count(*) AS total FROM incident WHERE created_at >= ? AND created_at < ? GROUP BY status",
                range, incidentStatus);
        grouped("SELECT category AS label, count(*) AS total FROM event WHERE " + eventTime
                + " >= ? AND " + eventTime + " < ? GROUP BY category ORDER BY category", range, eventCategories);
        // Each record counts once per evidence category, even if it has several matching events.
        // Records with no remaining evidence are still represented after retention removes their links.
        grouped("""
                SELECT COALESCE(e.category, 'UNCATEGORIZED') AS label, count(DISTINCT a.alert_id) AS total
                  FROM alert a
                  LEFT JOIN alert_event ae ON ae.alert_id = a.alert_id
                  LEFT JOIN event e ON e.event_id = ae.event_id
                 WHERE a.created_at >= ? AND a.created_at < ?
                 GROUP BY label ORDER BY label
                """, range, alertCategories);
        grouped("""
                SELECT COALESCE(evidence.category, 'UNCATEGORIZED') AS label, count(*) AS total
                  FROM incident i
                  LEFT JOIN LATERAL (
                      SELECT DISTINCT e.category
                        FROM incident_alert ia
                        JOIN alert_event ae ON ae.alert_id = ia.alert_id
                        JOIN event e ON e.event_id = ae.event_id
                       WHERE ia.incident_id = i.incident_id
                  ) evidence ON true
                 WHERE i.created_at >= ? AND i.created_at < ?
                 GROUP BY label ORDER BY label
                """, range, incidentCategories);
        grouped("SELECT rule_id AS label, count(*) AS total FROM alert WHERE created_at >= ? AND created_at < ? "
                + "GROUP BY rule_id ORDER BY rule_id", range, rules);

        List<RecentAlert> recent = jdbc.query("""
                SELECT alert_id, rule_id, severity, status, entity_key, reason, created_at
                FROM alert WHERE created_at >= ? AND created_at < ?
                AND severity IN ('HIGH','CRITICAL')
                ORDER BY created_at DESC, alert_id DESC LIMIT 10
                """, (rs, row) -> new RecentAlert(rs.getLong("alert_id"), rs.getString("rule_id"),
                rs.getString("severity"), rs.getString("status"), rs.getString("entity_key"),
                rs.getString("reason"), rs.getObject("created_at", OffsetDateTime.class)),
                range.from(), range.to());

        return new Summary(range.period(), range.from(), range.to(), refreshed,
                events, alerts, incidents, openSeverity, severity, alertStatus, incidentStatus,
                eventCategories, alertCategories, incidentCategories, rules, recent, trend(range));
    }

    /** Same filtered records as the dashboard, in an ordinary Excel-readable file. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public String csv(String type, Range range) {
        return switch (type) {
            case "summary" -> summaryCsv(summary(range));
            case "alerts" -> recordsCsv("""
                    SELECT alert_id::text AS id, created_at::text AS time, rule_id, severity,
                           status, entity_key, reason
                    FROM alert WHERE created_at >= ? AND created_at < ?
                    ORDER BY created_at DESC, alert_id DESC LIMIT 5001
                    """, range, "alertId,createdAt,ruleId,severity,status,entityKey,reason\r\n", 7);
            case "incidents" -> recordsCsv("""
                    SELECT i.incident_id::text AS id, i.created_at::text AS time,
                           i.title, i.severity, i.status, COALESCE(u.username,'') AS owner,
                           COALESCE(i.resolution,'') AS resolution
                    FROM incident i LEFT JOIN app_user u ON i.owner_id = u.user_id
                    WHERE i.created_at >= ? AND i.created_at < ?
                    ORDER BY i.created_at DESC, i.incident_id DESC LIMIT 5001
                    """, range, "incidentId,createdAt,title,severity,status,owner,resolution\r\n", 7);
            default -> throw bad("type must be summary, alerts, or incidents");
        };
    }

    private long count(String table, String timestamp, Range r) {
        // table and column names only come from fixed calls above, never user input.
        Long count = jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE " + timestamp
                + " >= ? AND " + timestamp + " < ?", Long.class, r.from(), r.to());
        return count == null ? 0 : count;
    }

    private void grouped(String sql, Range range, Map<String, Long> target) {
        jdbc.query(sql, rs -> {
            target.put(rs.getString("label"), rs.getLong("total"));
        }, range.from(), range.to());
    }

    private Map<String, Long> choices(String... labels) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (String label : labels) result.put(label, 0L);
        return result;
    }

    private List<TrendPoint> trend(Range range) {
        long seconds = range.bucketMinutes() * 60L;
        long start = Math.floorDiv(range.from().toEpochSecond(), seconds) * seconds;
        long end = range.to().toEpochSecond();
        // Zero-fill buckets so graphs don't suddenly vanish on quiet days.
        Map<Long, long[]> buckets = new LinkedHashMap<>();
        // Initialize empty buckets for events, alerts, and incidents
        for (long at = start; at < end; at += seconds) buckets.put(at, new long[3]);
        String interval = switch (range.bucketMinutes()) {
            case 5 -> "5 minutes";
            case 60 -> "1 hour";
            default -> "1 day";
        };
        // interval comes from the fixed choices above; user text never becomes SQL.
        String bin = "date_bin(INTERVAL '" + interval + "', %s, TIMESTAMPTZ '1970-01-01 00:00:00+00')";
        fillTrend("event", "COALESCE(occurred_at, received_at)", bin, range, buckets, 0);
        fillTrend("alert", "created_at", bin, range, buckets, 1);
        fillTrend("incident", "created_at", bin, range, buckets, 2);
        List<TrendPoint> result = new ArrayList<>();
        for (var bucket : buckets.entrySet()) {
            result.add(new TrendPoint(OffsetDateTime.ofInstant(Instant.ofEpochSecond(bucket.getKey()),
                    ZoneOffset.UTC), bucket.getValue()[0], bucket.getValue()[1], bucket.getValue()[2]));
        }
        return result;
    }

    private void fillTrend(String table, String time, String bin, Range range,
                           Map<Long, long[]> buckets, int index) {
        String expression = bin.formatted(time);
        String sql = "SELECT " + expression + " AS bucket, count(*) AS total FROM " + table
                + " WHERE " + time + " >= ? AND " + time + " < ? GROUP BY bucket ORDER BY bucket";
        jdbc.query(sql, rs -> {
            long at = rs.getObject("bucket", OffsetDateTime.class).toEpochSecond();
            long[] counts = buckets.get(at);
            if (counts != null) counts[index] = rs.getLong("total");
        }, range.from(), range.to());
    }

    private String summaryCsv(Summary summary) {
        StringBuilder out = new StringBuilder("section,name,value\r\n");
        csvRow(out, "period", "from", summary.from().toString());
        csvRow(out, "period", "to", summary.to().toString());
        csvRow(out, "totals", "events", Long.toString(summary.eventCount()));
        csvRow(out, "totals", "alerts", Long.toString(summary.alertCount()));
        csvRow(out, "totals", "incidents", Long.toString(summary.incidentCount()));
        section(out, "open_alerts_by_severity", summary.openAlertsBySeverity());
        section(out, "alerts_by_severity", summary.alertsBySeverity());
        section(out, "alerts_by_status", summary.alertsByStatus());
        section(out, "incidents_by_status", summary.incidentsByStatus());
        section(out, "events_by_category", summary.eventsByCategory());
        // Include alert and incident category counts in the CSV
        section(out, "alerts_by_category", summary.alertsByCategory());
        section(out, "incidents_by_category", summary.incidentsByCategory());
        section(out, "alerts_by_rule", summary.alertsByRule());
        for (TrendPoint point : summary.trend()) {
            csvRow(out, "trend_events", point.start().toString(), Long.toString(point.events()));
            csvRow(out, "trend_alerts", point.start().toString(), Long.toString(point.alerts()));
            csvRow(out, "trend_incidents", point.start().toString(), Long.toString(point.incidents()));
        }
        return out.toString();
    }

    private void section(StringBuilder out, String section, Map<String, Long> values) {
        values.forEach((name, value) -> csvRow(out, section, name, Long.toString(value)));
    }

    private String recordsCsv(String sql, Range range, String header, int columns) {
        List<String[]> records = jdbc.query(sql, (rs, row) -> row(rs, columns),
                range.from(), range.to());
        if (records.size() > EXPORT_LIMIT) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "Too many rows to export; select a shorter period (max 5000)");
        }
        StringBuilder out = new StringBuilder(header);
        for (String[] cells : records) csvRow(out, cells);
        return out.toString();
    }

    private String[] row(ResultSet rs, int columns) throws SQLException {
        String[] values = new String[columns];
        for (int column = 1; column <= columns; column++) values[column - 1] = rs.getString(column);
        return values;
    }

    private void csvRow(StringBuilder out, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) out.append(',');
            String value = cells[i] == null ? "" : cells[i].replace('\r', ' ').replace('\n', ' ');
            // Spreadsheet formulas must NEVER come from an untrusted alert reason/title.
            if (value.stripLeading().matches("^[=+@\\-].*")) value = "'" + value;
            out.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        out.append("\r\n");
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
