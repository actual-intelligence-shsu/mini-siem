package edu.shsu.minisiem.administration;

import static org.junit.jupiter.api.Assertions.*;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/** This one uses a REAL committed transaction to verify rollback after a SQL error. */
@SpringBootTest
class RetentionRollbackIntegrationTests {
    @Autowired RetentionService retention;
    @Autowired JdbcTemplate jdbc;

    @Test
    void auditForeignKeyFailureRestoresAlreadyDeletedEvidence() {
        // A fixture older than normal dev data, so it cannot delete someone's demo logs.
        var old = OffsetDateTime.parse("1400-01-01T00:00:00Z");
        var cutoff = OffsetDateTime.parse("1500-01-01T00:00:00Z");
        String tag = UUID.randomUUID().toString().substring(0, 10);
        long owner = jdbc.queryForObject("""
                INSERT INTO app_user(username,role) VALUES (?,'ADMIN') RETURNING user_id
                """, Long.class, "rollback_" + tag);
        long source = jdbc.queryForObject("""
                INSERT INTO source(name,category) VALUES (?,'IAM') RETURNING source_id
                """, Long.class, "rollback_src_" + tag);
        long batch = jdbc.queryForObject("""
                INSERT INTO import_batch(source_id,uploaded_by,status)
                VALUES (?,?,'COMPLETED') RETURNING batch_id
                """, Long.class, source, owner);
        long event = jdbc.queryForObject("""
                INSERT INTO event(batch_id,source_id,received_at,occurred_at,time_quality,
                                  category,event_type,outcome,raw_json,fingerprint)
                VALUES (?,?,?,?,'ORIGINAL','IAM','LOGIN','FAILED','{}'::jsonb,?)
                RETURNING event_id
                """, Long.class, batch, source, old, old,
                UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""));
        long alert = jdbc.queryForObject("""
                INSERT INTO alert(rule_id,severity,reason,entity_key,match_key)
                VALUES ('DET-01','MEDIUM','Rollback check','test',?) RETURNING alert_id
                """, Long.class, "rollback_alert_" + tag);
        jdbc.update("INSERT INTO alert_event(alert_id,event_id) VALUES (?,?)", alert, event);

        try {
            var preview = retention.preview(cutoff);
            assertEquals(1, preview.events());
            assertEquals(1, preview.alerts());
            assertEquals(0, preview.incidentsAffected());
            // The -1 user ID is not real. The SUCCESS audit INSERT fails *after* deletes.
            assertThrows(DataIntegrityViolationException.class, () -> retention.purge(
                    new RetentionService.PurgeRequest(cutoff, 1, 1, 0, "PURGE"),
                    -1, "not-a-real-user"));
            // If @Transactional did not work, these rows would already be gone.
            assertEquals(1, count("SELECT count(*) FROM event WHERE event_id=?", event));
            assertEquals(1, count("SELECT count(*) FROM alert WHERE alert_id=?", alert));
            assertEquals(1, count("SELECT count(*) FROM alert_event WHERE alert_id=?", alert));
        } finally {
            jdbc.update("DELETE FROM alert_event WHERE alert_id=?", alert);
            jdbc.update("DELETE FROM alert WHERE alert_id=?", alert);
            jdbc.update("DELETE FROM event WHERE event_id=?", event);
            jdbc.update("DELETE FROM import_batch WHERE batch_id=?", batch);
            jdbc.update("DELETE FROM source WHERE source_id=?", source);
            jdbc.update("DELETE FROM app_user WHERE user_id=?", owner);
        }
    }

    private int count(String sql, Object... values) {
        return jdbc.queryForObject(sql, Integer.class, values);
    }
}
