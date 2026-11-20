package edu.shsu.minisiem.detection;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Transactional bridge from accepted events to evidence-backed, deduplicated alerts. */
@Service
public class DetectionEngine {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public DetectionEngine(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Safe to call again: a stable match_key keeps the same burst from duplicating. */
    @Transactional
    public int runBatch(long batchId) {
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM import_batch WHERE batch_id=?", Integer.class, batchId);
        if (exists == null || exists == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Import batch not found");
        }
        Map<String, DetectionRules.Config> configs = configurations();
        // work out how much surrounding history the enabled rules need. a suspicious pattern may span more than one uploaded file >.<
        long lookback = 3600;
        for (DetectionRules.Config config : configs.values()) {
            if (!config.enabled()) continue;
            if (Set.of("DET-01", "DET-02", "DET-05", "DET-07").contains(config.ruleId())) {
                lookback = Math.max(lookback, config.number("window_seconds")
                        + ("DET-02".equals(config.ruleId()) ? config.number("approval_lookahead_seconds") : 0));
            } else if ("DET-08".equals(config.ruleId())) {
                lookback = Math.max(lookback, (long) config.number("bucket_seconds")
                        * (config.number("baseline_periods") + 2));
            }
        }
        // Look on *both* sides of the new records: an older batch can arrive late,
        // or the MFA approval might arrive in the next upload.
        List<Instant[]> bounds = jdbc.query("""
                SELECT MIN(occurred_at) AS earliest, MAX(occurred_at) AS latest
                FROM event WHERE batch_id=? AND time_quality='ORIGINAL'
                """, (rs, row) -> new Instant[] { instant(rs.getTimestamp("earliest")),
                        instant(rs.getTimestamp("latest")) }, batchId);
        Instant[] range = bounds.getFirst();
        Timestamp from = range[0] == null ? null : Timestamp.from(range[0].minusSeconds(lookback));
        Timestamp to = range[1] == null ? null : Timestamp.from(range[1].plusSeconds(lookback));

        List<DetectionRules.Event> events = jdbc.query("""
                SELECT event_id, batch_id, source_id, category, event_type, outcome, account_key,
                       host, src_ip::text AS src_ip, dst_ip::text AS dst_ip, dst_port,
                       domain, base_domain, occurred_at, time_quality
                  FROM event
                 WHERE batch_id=? OR (time_quality='ORIGINAL' AND occurred_at >= ? AND occurred_at <= ?)
                """, (rs, row) -> new DetectionRules.Event(
                rs.getLong("event_id"), rs.getLong("batch_id"), rs.getLong("source_id"),
                rs.getString("category"), rs.getString("event_type"), rs.getString("outcome"),
                rs.getString("account_key"), rs.getString("host"), rs.getString("src_ip"),
                rs.getString("dst_ip"), (Integer) rs.getObject("dst_port"),
                rs.getString("domain"), rs.getString("base_domain"),
                instant(rs.getTimestamp("occurred_at")), rs.getString("time_quality")),
                batchId, from, to);
        Set<Long> newEventIds = new HashSet<>();
        for (DetectionRules.Event event : events) {
            if (event.batchId() == batchId) newEventIds.add(event.id());
        }
        Map<String, DetectionRules.AccountStatus> statuses = latestAccounts();
        int created = 0;
        for (DetectionRules.Config config : configs.values()) {
            if (!config.enabled()) continue;
            for (DetectionRules.Match match : DetectionRules.evaluate(config, events, statuses)) {
                // Fixed a bug here where reprocessing unrelated old events could create
                // alerts not caused by the batch being imported. Only new evidence qualifies.
                if (match.evidence().stream().noneMatch(newEventIds::contains)) continue;
                if (saveMatch(config, match)) created++;
            }
        }
        return created;
    }

    public Map<String, DetectionRules.Config> configurations() {
        Map<String, MutableConfig> all = new LinkedHashMap<>();
        jdbc.query("SELECT rule_id, default_severity, enabled FROM rule ORDER BY rule_id", rs -> {
            all.put(rs.getString("rule_id"), new MutableConfig(rs.getString("default_severity"),
                    rs.getBoolean("enabled")));
        });
        // Pick the newest saved value for each rule setting
        jdbc.query("""
                SELECT DISTINCT ON (rule_id, setting_name) rule_id, setting_name, value::text AS value, revision
                  FROM rule_setting ORDER BY rule_id, setting_name, revision DESC
                """, rs -> {
            MutableConfig config = all.get(rs.getString("rule_id"));
            if (config != null) {
                config.settings.put(rs.getString("setting_name"), jsonValue(rs.getString("value")));
                config.revisions.put(rs.getString("setting_name"), rs.getInt("revision"));
            }
        });
        Map<String, DetectionRules.Config> ready = new LinkedHashMap<>();
        all.forEach((key, value) -> ready.put(key, new DetectionRules.Config(key, value.severity,
                value.enabled, Map.copyOf(value.settings), Map.copyOf(value.revisions))));
        return ready;
    }

    // The inactive-account rule uses the account status in effect now.
    // Also this is separate from the historical context saved on individual events.
    private Map<String, DetectionRules.AccountStatus> latestAccounts() {
        Map<String, DetectionRules.AccountStatus> statuses = new HashMap<>();
        jdbc.query("""
                SELECT a.account_key, c.status, c.revision_no
                  FROM account a
                  JOIN LATERAL (
                       SELECT status, revision_no FROM account_context_revision r
                        WHERE r.account_id=a.account_id AND r.effective_at <= CURRENT_TIMESTAMP
                        ORDER BY r.effective_at DESC, r.revision_no DESC LIMIT 1
                  ) c ON TRUE
                """, rs -> {
            statuses.put(rs.getString("account_key"),
                    new DetectionRules.AccountStatus(rs.getString("status"), rs.getInt("revision_no")));
        });
        return statuses;
    }

    private boolean saveMatch(DetectionRules.Config config, DetectionRules.Match match) {
        // A rule, affected entity, and starting point identify the same match.
        // rechecking it should add evidence to the existing alert
        String key = digest(match.ruleId() + "\n" + match.entityKey() + "\n" + match.anchor());
        String metrics = json.writeValueAsString(match.metrics());
        String snapshot = json.writeValueAsString(config.snapshot());
        List<Long> inserted = jdbc.query("""
                INSERT INTO alert(rule_id, severity, reason, window_start, window_end,
                                  metrics_json, settings_snapshot, entity_key, match_key)
                VALUES (?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?, ?)
                ON CONFLICT (match_key) DO NOTHING RETURNING alert_id
                """, (rs, row) -> rs.getLong(1), match.ruleId(), match.severity(), match.reason(),
                timestamp(match.from()), timestamp(match.to()), metrics, snapshot,
                match.entityKey(), key);
        Long alertId;
        boolean created = !inserted.isEmpty();
        if (created) {
            alertId = inserted.getFirst();
        } else {
            List<Long> ids = jdbc.query("SELECT alert_id FROM alert WHERE match_key=?",
                    (rs, row) -> rs.getLong(1), key);
            if (ids.isEmpty()) throw new IllegalStateException("Alert deduplication did not locate match");
            alertId = ids.getFirst();
            // A later MFA approval can raise a previously saved MEDIUM denial burst to HIGH.
            // Keep the original settings snapshot and analyst disposition unchanged.
            if ("HIGH".equals(match.severity()) || "CRITICAL".equals(match.severity())) {
                jdbc.update("""
                        UPDATE alert SET severity=?, reason=?, metrics_json=CAST(? AS jsonb),
                                         window_end=?, row_version=row_version+1
                         WHERE alert_id=? AND CASE severity
                              WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2
                              WHEN 'HIGH' THEN 3 WHEN 'CRITICAL' THEN 4 END
                            < CASE ? WHEN 'LOW' THEN 1 WHEN 'MEDIUM' THEN 2
                                WHEN 'HIGH' THEN 3 WHEN 'CRITICAL' THEN 4 END
                        """, match.severity(), match.reason(), metrics, timestamp(match.to()),
                        alertId, match.severity());
            }
        }
        for (Long eventId : match.evidence()) {
            jdbc.update("INSERT INTO alert_event(alert_id, event_id) VALUES (?, ?) ON CONFLICT DO NOTHING",
                    alertId, eventId);
        }
        return created;
    }

    private Object jsonValue(String text) {
        JsonNode value = json.readTree(text);
        if (value.isIntegralNumber()) return value.longValue();
        if (value.isNumber()) return value.doubleValue();
        if (value.isArray()) {
            List<Integer> numbers = new ArrayList<>();
            value.forEach(item -> numbers.add(item.intValue()));
            return List.copyOf(numbers);
        }
        throw new IllegalArgumentException("Unexpected rule setting JSON: " + text);
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }
    private static Instant instant(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }

    private static final class MutableConfig {
        final String severity;
        final boolean enabled;
        final Map<String, Object> settings = new LinkedHashMap<>();
        final Map<String, Integer> revisions = new LinkedHashMap<>();
        MutableConfig(String severity, boolean enabled) {
            this.severity = severity;
            this.enabled = enabled;
        }
    }
}
