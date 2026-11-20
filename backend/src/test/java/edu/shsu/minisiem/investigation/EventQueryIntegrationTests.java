package edu.shsu.minisiem.investigation;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** PostgreSQL search checks, including null timestamps and real alert evidence links. */
@SpringBootTest
@Transactional
class EventQueryIntegrationTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired EventQueryService service;
    private long sourceId, batchId, firstId, secondId, unknownId, alertId;
    private String accountKey;

    @BeforeEach
    void seed() {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        accountKey = "search_" + unique;
        long actor = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?, 'ADMIN') RETURNING user_id",
                Long.class, "search_admin_" + unique);
        sourceId = jdbc.queryForObject("INSERT INTO source(name,category) VALUES (?, 'IAM') RETURNING source_id",
                Long.class, "search_source_" + unique);
        batchId = jdbc.queryForObject("""
                INSERT INTO import_batch(source_id, uploaded_by, status) VALUES (?, ?, 'COMPLETED') RETURNING batch_id
                """, Long.class, sourceId, actor);
        long accountId = jdbc.queryForObject("INSERT INTO account(account_key) VALUES (?) RETURNING account_id",
                Long.class, accountKey);
        long revisionId = jdbc.queryForObject("""
                INSERT INTO account_context_revision(account_id, revision_no, status, department,
                                                     privileged, effective_at)
                VALUES (?,1,'TERMINATED','IT',false,'2026-01-01T00:00:00Z') RETURNING revision_id
                """, Long.class, accountId);
        firstId = insert(accountId, revisionId, accountKey, "2026-11-10T13:00:00Z",
                "ORIGINAL", "failed", "gateway_%", "192.0.2.10", "203.0.113.20",
                "{\"marker\":\"first\",\"event_type\":\"login\"}");
        secondId = insert(accountId, revisionId, accountKey, "2026-11-10T12:00:00Z",
                "ORIGINAL", "success", "other-host", "192.0.2.11", null,
                "{\"marker\":\"second\"}");
        unknownId = insert(null, null, null, null, "UNKNOWN", "failed", null, null, null,
                "{\"marker\":\"no-timestamp\"}");
        alertId = jdbc.queryForObject("""
                INSERT INTO alert(rule_id,severity,reason,entity_key,match_key)
                VALUES ('DET-03','HIGH','Terminated account login',?,?) RETURNING alert_id
                """, Long.class, accountKey, "search_alert_" + unique);
        jdbc.update("INSERT INTO alert_event(alert_id,event_id) VALUES (?,?)", alertId, firstId);
    }

    @Test
    void paginatesNewestFirstAndKeepsUnknownTimestamps() {
        var all = service.search(filters());
        assertEquals(3, all.totalElements());
        assertEquals(3, all.content().size());
        assertEquals(firstId, all.content().get(0).eventId());
        assertEquals(secondId, all.content().get(1).eventId());
        assertEquals(unknownId, all.content().get(2).eventId());
        assertNull(all.content().get(2).occurredAt()); // don't invent timestamps plz :3
        assertEquals("UNKNOWN", all.content().get(2).timeQuality());
        assertTrue(all.content().get(0).sourceName().startsWith("search_source_"));

        var pageTwo = new EventQueryService.Filters(1, 2, null, null, null, batchId,
                null, null, null, null, null, null, null, null, null, null, null, null);
        var page = service.search(pageTwo);
        assertEquals(3, page.totalElements());
        assertEquals(1, page.content().size());
        assertEquals(unknownId, page.content().getFirst().eventId());
    }

    @Test
    void combinesTimeSourceAndAccountFilters() {
        var search = new EventQueryService.Filters(0, 25,
                OffsetDateTime.parse("2026-11-10T12:30:00Z"), OffsetDateTime.parse("2026-11-10T13:30:00Z"),
                sourceId, batchId, "IAM", "login", "failed", accountKey,
                "gateway_%", "192.0.2.10", "203.0.113.20", "example.test", "ORIGINAL", null, null, null);
        var result = service.search(search);
        assertEquals(1, result.totalElements());
        assertEquals(firstId, result.content().getFirst().eventId());

        var onlyUnknown = new EventQueryService.Filters(0, 25, null, null, null, batchId,
                null, null, null, null, null, null, null, null, "UNKNOWN", null, null, null);
        assertEquals(unknownId, service.search(onlyUnknown).content().getFirst().eventId());

        var timeRange = new EventQueryService.Filters(0, 25, OffsetDateTime.parse("2026-11-10T00:00:00Z"),
                null, null, batchId, null, null, null, null, null, null, null, null, null, null, null, null);
        assertEquals(2, service.search(timeRange).totalElements()); // UNKNOWN has no occurred_at
    }

    @Test
    void filtersByAlertEvidenceAndSeverityWithoutDuplicates() {
        var byAlert = new EventQueryService.Filters(0, 25, null, null, null, null,
                null, null, null, null, null, null, null, null, null, "HIGH", alertId, null);
        var matches = service.search(byAlert);
        assertEquals(1, matches.totalElements());
        assertEquals(firstId, matches.content().getFirst().eventId());
        assertEquals(1, matches.content().getFirst().alertCount());
        var otherSeverity = new EventQueryService.Filters(0, 25, null, null, null, batchId,
                null, null, null, null, null, null, null, null, null, "LOW", null, null);
        assertEquals(0, service.search(otherSeverity).totalElements());
    }

    @Test
    void detailHasRawLogSavedContextAndLinkedAlerts() {
        var detail = service.detail(firstId);
        assertEquals(sourceId, detail.event().sourceId());
        assertEquals(batchId, detail.event().batchId());
        assertEquals("192.0.2.10", detail.event().sourceIp());
        assertEquals(443, detail.event().destinationPort());
        assertTrue(detail.rawJson().contains("\"marker\""));
        assertTrue(detail.rawJson().contains("first"));
        assertEquals(64, detail.fingerprint().length());
        assertEquals("example.test", detail.baseDomain());
        assertNotNull(detail.contextAtImport());
        assertEquals("TERMINATED", detail.contextAtImport().status());
        assertEquals("IT", detail.contextAtImport().department());
        assertEquals(1, detail.alerts().size());
        assertEquals(alertId, detail.alerts().getFirst().alertId());
        assertEquals("HIGH", detail.alerts().getFirst().severity());
        assertNull(service.detail(unknownId).contextAtImport());
        assertTrue(service.detail(unknownId).alerts().isEmpty());
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(ResponseStatusException.class,
                () -> service.detail(Long.MAX_VALUE)).getStatusCode());
    }

    @Test
    void keywordSearchEscapesSqlWildcardsAndMatchesPlainText() {
        // Verify keyword search treats percent as a literal
        var percent = new EventQueryService.Filters(0, 25, null, null, null, batchId,
                null, null, null, null, null, null, null, null, null, null, null, "%");
        assertEquals(firstId, service.search(percent).content().getFirst().eventId());
        assertEquals(1, service.search(percent).totalElements());
        var login = new EventQueryService.Filters(0, 25, null, null, null, batchId,
                null, null, null, null, null, null, null, null, null, null, null, "LOGIN");
        assertEquals(3, service.search(login).totalElements());
    }

    @Test
    void badFiltersReturn400RatherThanDatabaseErrors() {
        assertBad(new EventQueryService.Filters(0, 0, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null));
        assertBad(new EventQueryService.Filters(0, 25, OffsetDateTime.parse("2026-11-11T00:00:00Z"),
                OffsetDateTime.parse("2026-11-10T00:00:00Z"), null, null,
                null, null, null, null, null, null, null, null, null, null, null, null));
        assertBad(new EventQueryService.Filters(0, 25, null, null, null, null,
                null, null, null, null, null, "not-an-ip", null, null, null, null, null, null));
        assertBad(new EventQueryService.Filters(0, 25, null, null, null, null,
                null, null, null, null, null, null, null, null, null, "SUPER", null, null));
    }

    private void assertBad(EventQueryService.Filters filters) {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class,
                () -> service.search(filters)).getStatusCode());
    }

    private long insert(Long accountId, Long revisionId, String key, String time,
                        String quality, String outcome, String host, String srcIp,
                        String dstIp, String rawJson) {
        String fingerprint = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        return jdbc.queryForObject("""
                INSERT INTO event (batch_id,source_id,account_id,context_revision_id,account_key,
                                   occurred_at,time_quality,category,event_type,outcome,host,
                                   src_ip,dst_ip,dst_port,domain,base_domain,raw_json,fingerprint)
                VALUES (?,?,?,?,?,?,?,'IAM','login',?,?,CAST(? AS inet),CAST(? AS inet),
                        443,'example.test','example.test',CAST(? AS jsonb),?) RETURNING event_id
                """, Long.class, batchId, sourceId, accountId, revisionId, key,
                time == null ? null : Timestamp.from(Instant.parse(time)), quality, outcome,
                host, srcIp, dstIp, rawJson, fingerprint);
    }

    private EventQueryService.Filters filters() {
        return new EventQueryService.Filters(0, 25, null, null, null, batchId,
                null, null, null, null, null, null, null, null, null, null, null, null);
    }
}
