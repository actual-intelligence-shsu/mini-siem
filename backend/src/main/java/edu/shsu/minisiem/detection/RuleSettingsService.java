package edu.shsu.minisiem.detection;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Admin edits append new settings revisions; existing alert snapshots stay intact. */
@Service
public class RuleSettingsService {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public RuleSettingsService(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional
    public int revise(String ruleId, String setting, JsonNode value) {
        if (value == null || value.isNull()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Provide a JSON setting value");
        }
        // Lock the rule row so two admins cannot claim the same next revision.
        var locked = jdbc.query("SELECT rule_id FROM rule WHERE rule_id=? FOR UPDATE",
                (rs, index) -> rs.getString(1), ruleId);
        if (locked.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Detection rule not found");
        Integer existing = jdbc.queryForObject("""
                SELECT count(*) FROM rule_setting WHERE rule_id=? AND setting_name=?
                """, Integer.class, ruleId, setting);
        if (existing == null || existing == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown setting for this rule");
        }
        validate(setting, value);
        Integer revision = jdbc.queryForObject("""
                SELECT COALESCE(MAX(revision),0)+1 FROM rule_setting WHERE rule_id=? AND setting_name=?
                """, Integer.class, ruleId, setting);
        jdbc.update("""
                INSERT INTO rule_setting(rule_id, setting_name, value, revision)
                VALUES (?, ?, CAST(? AS jsonb), ?)
                """, ruleId, setting, json.writeValueAsString(value), revision);
        return revision;
    }

    @Transactional
    public void toggle(String ruleId, boolean enabled) {
        if (jdbc.update("UPDATE rule SET enabled=? WHERE rule_id=?", enabled, ruleId) == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Detection rule not found");
        }
    }

    private static void validate(String name, JsonNode value) {
        if ("approved_outbound_ports".equals(name)) {
            if (!value.isArray() || value.size() > 65536) invalid();
            for (JsonNode part : value) {
                if (!part.isIntegralNumber() || !part.canConvertToInt()
                        || part.intValue() < 0 || part.intValue() > 65535) invalid();
            }
            return;
        }
        if ("minimum_ratio".equals(name)) {
            if (!value.isNumber() || value.doubleValue() < 1 || value.doubleValue() > 100) invalid();
            return;
        }
        if (!value.isIntegralNumber() || !value.canConvertToInt()
                || value.intValue() < 1 || value.intValue() > 100_000) invalid();
        if ("bucket_seconds".equals(name) && value.intValue() > 86_400) invalid();
        if ("baseline_periods".equals(name) && value.intValue() > 24) invalid();
        if (name.endsWith("seconds") && value.intValue() > 604_800) invalid();
    }

    private static void invalid() {
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid rule setting value");
    }
}
