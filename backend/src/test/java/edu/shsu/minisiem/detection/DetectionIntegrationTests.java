package edu.shsu.minisiem.detection;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import edu.shsu.minisiem.access.UserPrincipal;
import edu.shsu.minisiem.administration.service.AuditService;
import edu.shsu.minisiem.ingestion.IngestService;
import edu.shsu.minisiem.ingestion.IngestSummary;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Database-backed upload, evidence, status, revision and idempotency checks. */
@SpringBootTest
@Transactional
class DetectionIntegrationTests {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private IngestService ingestion;
    @Autowired private DetectionEngine engine;
    @Autowired private RuleSettingsService settings;
    @Autowired private JsonMapper json;

    @Test
    void uploadsCreateEvidenceBackedAlertsAndDedupAcrossReplays() throws Exception {
        String key = "det_account_" + suffix();
        String admin = "det_admin_" + suffix();
        long userId = admin(admin);
        long sourceId = source("IAM");
        long accountId = jdbc.queryForObject("INSERT INTO account(account_key) VALUES (?) RETURNING account_id",
                Long.class, key);
        jdbc.update("""
                INSERT INTO account_context_revision(account_id, revision_no, status, effective_at)
                VALUES (?, 1, 'TERMINATED', '2026-01-01T00:00:00Z'::timestamptz)
                """, accountId);
        StringBuilder input = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            input.append("{\"event_type\":\"login\",\"outcome\":\"failed\",\"account_key\":\"")
                    .append(key).append("\",\"timestamp\":\"2026-11-09T12:0")
                    .append(i).append(":00Z\"}\n");
        }
        IngestSummary result = ingestion.ingest(sourceId, admin, bytes(input.toString()));
        assertEquals(5, result.accepted());
        assertEquals("COMPLETED", result.detectionStatus());
        assertEquals(6, result.alerts()); // five DET-03 alerts + one DET-01 burst
        assertEquals("COMPLETED", jdbc.queryForObject(
                "SELECT status FROM import_batch WHERE batch_id=?", String.class, result.batchId()));
        assertEquals(5, jdbc.queryForObject("""
                SELECT count(*) FROM alert_event ae JOIN alert a ON ae.alert_id=a.alert_id
                 WHERE a.rule_id='DET-01' AND a.entity_key=?
                """, Integer.class, key));
        assertEquals(5, jdbc.queryForObject("""
                SELECT count(*) FROM alert WHERE rule_id='DET-03' AND entity_key=?
                """, Integer.class, key));
        long alertId = jdbc.queryForObject("SELECT alert_id FROM alert WHERE rule_id='DET-01' AND entity_key=?",
                Long.class, key);
        AuditService audit = mock(AuditService.class);
        AlertController api = new AlertController(jdbc, audit, json);
        var evidence = api.detail(alertId).evidence();
        assertEquals(5, evidence.size());
        assertTrue(evidence.stream().allMatch(event -> event.contextAtImport() != null
                && "TERMINATED".equals(event.contextAtImport().status())));
        assertEquals(1, api.queue(0, 25, null, null, "DET-01", key, null, null, null, "newest").totalElements());
        // Verify keyword filtering and severity ordering
        var search = api.queue(0, 25, "NEW", null, null, key, null, null, "det-0", "severity");
        assertEquals(6, search.totalElements());
        assertEquals("HIGH", search.content().getFirst().severity());
        assertEquals("MEDIUM", search.content().getLast().severity());
        var byLabel = api.queue(0, 25, null, null, null, key, null, null,
                String.format("ALT-%03d", alertId), "oldest");
        assertEquals(alertId, byLabel.content().getFirst().alertId());
        assertEquals(0, api.queue(0, 25, null, null, null, key, null, null, "%", "newest").totalElements());
        assertTrue(api.summary().ruleIds().contains("DET-08"));
        var changed = api.changeStatus(alertId, new AlertController.StatusChange("IN_REVIEW", null, 1),
                new UserPrincipal(userId, admin, "ADMIN", true));
        assertEquals("IN_REVIEW", changed.alert().status());
        assertEquals(2, changed.alert().rowVersion());
        verify(audit).logAction(eq(userId), eq(admin), eq("ALERT_DISPOSITION"), eq("ALERT"),
                eq(Long.toString(alertId)), isNull(), eq("SUCCESS"), anyString());
        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> api.changeStatus(alertId, new AlertController.StatusChange("RESOLVED", null, 1),
                        new UserPrincipal(userId, admin, "ADMIN", true)));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> api.changeStatus(alertId, new AlertController.StatusChange("DISMISSED", "", 2),
                        new UserPrincipal(userId, admin, "ADMIN", true))).getStatusCode());
        IngestSummary duplicate = ingestion.ingest(sourceId, admin, bytes(input.toString()));
        assertEquals(0, duplicate.accepted());
        assertEquals(5, duplicate.duplicates());
        assertEquals(0, duplicate.alerts());
        assertEquals(6, jdbc.queryForObject("SELECT count(*) FROM alert WHERE entity_key=?", Integer.class, key));
        assertEquals(0, engine.runBatch(result.batchId()));
    }

    @Test
    void approvalInLaterBatchPromotesExistingMfaAlert() throws Exception {
        String admin = "mfa_admin_" + suffix();
        String account = "mfa_identity_" + suffix();
        admin(admin);
        long sourceId = source("MFA");
        StringBuilder denials = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            denials.append("{\"event_type\":\"mfa_prompt\",\"outcome\":\"deny\",\"account_key\":\"")
                    .append(account).append("\",\"timestamp\":\"2026-11-09T12:0")
                    .append(i).append(":00Z\"}\n");
        }
        var first = ingestion.ingest(sourceId, admin, bytes(denials.toString()));
        assertEquals(1, first.alerts());
        long alertId = jdbc.queryForObject("SELECT alert_id FROM alert WHERE rule_id='DET-02' AND entity_key=?",
                Long.class, account);
        assertEquals("MEDIUM", jdbc.queryForObject("SELECT severity FROM alert WHERE alert_id=?", String.class, alertId));
        var second = ingestion.ingest(sourceId, admin, bytes("{\"event_type\":\"mfa_prompt\",\"outcome\":\"approved\",\"account_key\":\""
                + account + "\",\"timestamp\":\"2026-11-09T12:03:00Z\"}\n"));
        assertEquals(0, second.alerts()); // upgraded existing match, not another alert
        assertEquals("HIGH", jdbc.queryForObject("SELECT severity FROM alert WHERE alert_id=?", String.class, alertId));
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM alert_event WHERE alert_id=?", Integer.class, alertId));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM alert WHERE rule_id='DET-02' AND entity_key=?", Integer.class, account));
    }

    @Test
    void ruleSettingsAreAppendOnlyAndValidated() {
        var before = engine.configurations().get("DET-01");
        int current = before.revisions().get("min_failed_logins");
        int revised = settings.revise("DET-01", "min_failed_logins", json.readTree("7"));
        assertEquals(current + 1, revised);
        assertEquals(7L, engine.configurations().get("DET-01").values().get("min_failed_logins"));
        assertEquals(current + 1, jdbc.queryForObject("""
                SELECT count(*) FROM rule_setting WHERE rule_id='DET-01' AND setting_name='min_failed_logins'
                """, Integer.class));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> settings.revise("DET-01", "min_failed_logins", json.readTree("-1"))).getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> settings.revise("DET-01", "imaginary", json.readTree("10"))).getStatusCode());
    }

    private long admin(String username) {
        return jdbc.queryForObject("INSERT INTO app_user(username, role) VALUES (?, 'ADMIN') RETURNING user_id",
                Long.class, username);
    }
    private long source(String category) {
        return jdbc.queryForObject("INSERT INTO source(name, category) VALUES (?, ?) RETURNING source_id",
                Long.class, "detection_" + suffix(), category);
    }
    private static String suffix() { return UUID.randomUUID().toString().substring(0, 8); }
    private static ByteArrayInputStream bytes(String data) {
        return new ByteArrayInputStream(data.getBytes(StandardCharsets.UTF_8));
    }
}
