package edu.shsu.minisiem.administration;

import static org.junit.jupiter.api.Assertions.*;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Tests REAL PostgreSQL foreign keys, deletion order, and audit history. */
@SpringBootTest
@Transactional
class RetentionIntegrationTests {
    @Autowired RetentionService retention;
    @Autowired JdbcTemplate jdbc;

    private static final OffsetDateTime CUTOFF = OffsetDateTime.parse("1900-01-01T00:00:00Z");
    private static final OffsetDateTime OLD = OffsetDateTime.parse("1800-01-01T00:00:00Z");
    private static final OffsetDateTime NEW = OffsetDateTime.parse("2026-11-01T00:00:00Z");

    @Test
    void previewUsesReceivedTimeAndDoesNotDeleteAnything() {
        Data data = sample();
        var view = retention.preview(CUTOFF);
        assertEquals(1, view.events());
        assertEquals(1, view.alerts());
        assertEquals(1, view.incidentsAffected());
        assertEquals(2, count("SELECT count(*) FROM event WHERE batch_id=?", data.batch()));
        // Old event timestamp with NEW receipt time is NOT secretly deleted.
        assertEquals(1, count("SELECT count(*) FROM event WHERE event_id=?", data.newEvent()));
    }

    @Test
    void purgeKeepsCasesAndNotesButRemovesAlertEvidenceTogether() {
        Data data = sample();
        var view = retention.preview(CUTOFF);
        var result = retention.purge(new RetentionService.PurgeRequest(CUTOFF,
                view.events(), view.alerts(), view.incidentsAffected(), "PURGE"),
                data.actor(), data.actorName());
        assertEquals(1, result.eventsDeleted());
        assertEquals(1, result.alertsDeleted());
        assertEquals(1, result.incidentsNoted());
        assertEquals(0, count("SELECT count(*) FROM event WHERE event_id=?", data.oldEvent()));
        assertEquals(1, count("SELECT count(*) FROM event WHERE event_id=?", data.newEvent()));
        assertEquals(0, count("SELECT count(*) FROM alert WHERE alert_id=?", data.alert()));
        assertEquals(0, count("SELECT count(*) FROM alert_event WHERE alert_id=?", data.alert()));
        assertEquals(0, count("SELECT count(*) FROM incident_alert WHERE incident_id=?", data.incident()));
        assertEquals(1, count("SELECT count(*) FROM incident WHERE incident_id=?", data.incident()));
        assertEquals(2, count("SELECT count(*) FROM incident_note WHERE incident_id=?", data.incident()));
        assertEquals(1, count("""
                SELECT count(*) FROM incident_note WHERE incident_id=?
                AND body LIKE 'Retention purge before%'
                """, data.incident()));
        assertEquals(1, count("SELECT count(*) FROM audit_entry WHERE audit_id=? AND action='RETENTION_PURGE'",
                result.auditId()));
    }

    @Test
    void stalePreviewAndWrongConfirmationCannotDeleteRecords() {
        Data data = sample();
        var stale = new RetentionService.PurgeRequest(CUTOFF, 2, 1, 1, "PURGE");
        assertEquals(409, assertThrows(ResponseStatusException.class, () ->
                retention.purge(stale, data.actor(), data.actorName())).getStatusCode().value());
        var unconfirmed = new RetentionService.PurgeRequest(CUTOFF, 1, 1, 1, "please");
        assertEquals(400, assertThrows(ResponseStatusException.class, () ->
                retention.purge(unconfirmed, data.actor(), data.actorName())).getStatusCode().value());
        assertEquals(1, count("SELECT count(*) FROM event WHERE event_id=?", data.oldEvent()));
        assertEquals(1, count("SELECT count(*) FROM alert WHERE alert_id=?", data.alert()));
    }

    @Test
    void invalidDatesAndEmptyPurgeAreRejected() {
        assertEquals(400, assertThrows(ResponseStatusException.class, () ->
                retention.preview(null)).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class, () ->
                retention.preview(OffsetDateTime.now().plusDays(2))).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class, () ->
                retention.purge(new RetentionService.PurgeRequest(CUTOFF, 0, 0, 0, "PURGE"),
                        1, "nobody")).getStatusCode().value());
    }

    @Test
    void repeatPreviewAfterPurgeShowsNothingLeftToDelete() {
        Data data = sample();
        var first = retention.preview(CUTOFF);
        retention.purge(new RetentionService.PurgeRequest(CUTOFF,
                first.events(), first.alerts(), first.incidentsAffected(), "PURGE"),
                data.actor(), data.actorName());
        var second = retention.preview(CUTOFF);
        assertEquals(0, second.events());
        assertEquals(0, second.alerts());
        assertEquals(0, second.incidentsAffected());
    }

    private record Data(long actor, String actorName, long batch, long oldEvent,
                        long newEvent, long alert, long incident) { }

    private Data sample() {
        String suffix = UUID.randomUUID().toString().substring(0, 10);
        String actorName = "retention_" + suffix;
        long actor = jdbc.queryForObject("""
                INSERT INTO app_user(username,role) VALUES (?,'ADMIN') RETURNING user_id
                """, Long.class, actorName);
        long source = jdbc.queryForObject("""
                INSERT INTO source(name,category) VALUES (?,'IAM') RETURNING source_id
                """, Long.class, "retention_src_" + suffix);
        long batch = jdbc.queryForObject("""
                INSERT INTO import_batch(source_id,uploaded_by,status)
                VALUES (?,?,'COMPLETED') RETURNING batch_id
                """, Long.class, source, actor);
        long oldEvent = event(batch, source, OLD, OLD);
        long newEvent = event(batch, source, OLD, NEW); // Old timestamp, newly received.
        long alert = jdbc.queryForObject("""
                INSERT INTO alert(rule_id,severity,reason,entity_key,match_key)
                VALUES ('DET-01','MEDIUM','Retention test','test',?) RETURNING alert_id
                """, Long.class, "retention_alert_" + suffix);
        jdbc.update("INSERT INTO alert_event(alert_id,event_id) VALUES (?,?),(?,?)",
                alert, oldEvent, alert, newEvent);
        long incident = jdbc.queryForObject("""
                INSERT INTO incident(title,severity,created_by)
                VALUES (?,'MEDIUM',?) RETURNING incident_id
                """, Long.class, "Retention case " + suffix, actor);
        jdbc.update("INSERT INTO incident_alert(incident_id,alert_id) VALUES (?,?)", incident, alert);
        jdbc.update("INSERT INTO incident_note(incident_id,author_id,body) VALUES (?,?,'Original case note')",
                incident, actor);
        return new Data(actor, actorName, batch, oldEvent, newEvent, alert, incident);
    }

    private long event(long batch, long source, OffsetDateTime occurred, OffsetDateTime received) {
        String fingerprint = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        return jdbc.queryForObject("""
                INSERT INTO event(batch_id, source_id, occurred_at, received_at,
                                  time_quality, category, event_type, outcome, raw_json, fingerprint)
                VALUES (?, ?, ?, ?, 'ORIGINAL', 'IAM', 'LOGIN', 'FAILED', '{}'::jsonb, ?)
                RETURNING event_id
                """, Long.class, batch, source, occurred, received, fingerprint);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }
}
