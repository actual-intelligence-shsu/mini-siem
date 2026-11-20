package edu.shsu.minisiem.reporting;

import static org.junit.jupiter.api.Assertions.*;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Real PostgreSQL calculations, not mock totals. All sample rows roll back after each test. */
@SpringBootTest
@Transactional
class ReportingIntegrationTests {
    private static final OffsetDateTime FROM = OffsetDateTime.parse("2024-03-11T10:00:00Z");
    private static final OffsetDateTime TO = OffsetDateTime.parse("2024-03-11T11:00:00Z");

    @Autowired JdbcTemplate jdbc;
    @Autowired ReportingService reports;

    @BeforeEach
    void sampleRecords() {
        String unique = UUID.randomUUID().toString().substring(0, 12);
        long analyst = jdbc.queryForObject("""
                INSERT INTO app_user(username,role) VALUES (?,'ANALYST') RETURNING user_id
                """, Long.class, "report_" + unique);
        long source = jdbc.queryForObject("""
                INSERT INTO source(name,category) VALUES (?,'IAM') RETURNING source_id
                """, Long.class, "report_source_" + unique);
        long batch = jdbc.queryForObject("""
                INSERT INTO import_batch(source_id, uploaded_by, status)
                VALUES (?,?,'COMPLETED') RETURNING batch_id
                """, Long.class, source, analyst);
        long firstEvent = event(batch, source, "IAM", "ORIGINAL", FROM.plusMinutes(15), FROM.plusMinutes(16));
        long secondEvent = event(batch, source, "IAM", "UNKNOWN", null, FROM.plusMinutes(35));
        long boundaryEvent = event(batch, source, "DNS", "ORIGINAL", TO, TO);

        long firstAlert = alert("DET-01", "HIGH", "NEW", "=1+1 dangerous text", FROM.plusMinutes(18));
        long alertWithoutEvidence = alert("DET-01", "HIGH", "RESOLVED", "Already reviewed", FROM.plusMinutes(20));
        alert("DET-02", "LOW", "NEW", "ordinary alert", FROM.plusMinutes(30));
        alert("DET-03", "CRITICAL", "NEW", "Outside reporting range", TO);

        long openIncident = incident(analyst, "OPEN", "=HYPERLINK(\"https://example.test\")", FROM.plusMinutes(41));
        incident(analyst, "CLOSED", "Closed case", FROM.plusMinutes(50));
        jdbc.update("INSERT INTO alert_event(alert_id,event_id) VALUES (?,?),(?,?),(?,?)",
                firstAlert, firstEvent, firstAlert, secondEvent, firstAlert, boundaryEvent);
        jdbc.update("INSERT INTO incident_alert(incident_id,alert_id) VALUES (?,?),(?,?)",
                openIncident, firstAlert, openIncident, alertWithoutEvidence);
    }

    @Test
    void summaryMatchesEventsAlertsAndIncidents() {
        var result = reports.summary(window());
        assertEquals(2, result.eventCount());
        assertEquals(3, result.alertCount());
        assertEquals(2, result.incidentCount());
        assertEquals(1L, result.openAlertsBySeverity().get("HIGH").longValue());
        assertEquals(1L, result.openAlertsBySeverity().get("LOW").longValue());
        assertEquals(0L, result.openAlertsBySeverity().get("CRITICAL").longValue());
        assertEquals(2L, result.alertsBySeverity().get("HIGH").longValue());
        assertEquals(2L, result.alertsByStatus().get("NEW").longValue());
        assertEquals(1L, result.alertsByStatus().get("RESOLVED").longValue());
        assertEquals(1L, result.incidentsByStatus().get("OPEN").longValue());
        assertEquals(1L, result.incidentsByStatus().get("CLOSED").longValue());
        assertEquals(2L, result.eventsByCategory().get("IAM").longValue());
        assertFalse(result.eventsByCategory().containsKey("DNS")); // the evidence event is outside the range
        assertEquals(1L, result.alertsByCategory().get("IAM").longValue());
        assertEquals(1L, result.alertsByCategory().get("DNS").longValue());
        assertEquals(2L, result.alertsByCategory().get("UNCATEGORIZED").longValue());
        assertEquals(1L, result.incidentsByCategory().get("IAM").longValue());
        assertEquals(1L, result.incidentsByCategory().get("DNS").longValue());
        assertEquals(1L, result.incidentsByCategory().get("UNCATEGORIZED").longValue());
        assertEquals(2L, result.alertsByRule().get("DET-01").longValue());
        assertEquals(1L, result.alertsByRule().get("DET-02").longValue());
        assertEquals(2, result.recentHighAlerts().size());
        assertNotNull(result.lastRefreshedAt());
        assertEquals(ZoneOffset.UTC, result.lastRefreshedAt().getOffset());
    }

    @Test
    void timeTrendIncludesEmptyBucketsAndUnknownTimeUsesReceipt() {
        var result = reports.summary(window());
        assertEquals(12, result.trend().size()); // an hour in 5-minute buckets
        assertEquals(FROM, result.trend().getFirst().start());
        assertEquals(2L, result.trend().stream().mapToLong(ReportingService.TrendPoint::events).sum());
        assertEquals(3L, result.trend().stream().mapToLong(ReportingService.TrendPoint::alerts).sum());
        assertEquals(2L, result.trend().stream().mapToLong(ReportingService.TrendPoint::incidents).sum());
        assertEquals(1L, result.trend().get(8).incidents()); // 10:40 bucket
        assertEquals(1L, result.trend().get(3).events()); // 10:15
        assertEquals(1L, result.trend().get(7).events()); // 10:35, UNKNOWN event
        assertEquals(0L, result.trend().getFirst().alerts());
    }

    @Test
    void summaryCsvUsesExactlyTheSameTotalsAndIncludesTrends() {
        String csv = reports.csv("summary", window());
        assertTrue(csv.startsWith("section,name,value\r\n"));
        assertTrue(csv.contains("\"totals\",\"events\",\"2\""));
        assertTrue(csv.contains("\"totals\",\"alerts\",\"3\""));
        assertTrue(csv.contains("\"totals\",\"incidents\",\"2\""));
        assertTrue(csv.contains("\"open_alerts_by_severity\",\"HIGH\",\"1\""));
        assertTrue(csv.contains("\"alerts_by_rule\",\"DET-01\",\"2\""));
        assertTrue(csv.contains("\"alerts_by_category\",\"DNS\",\"1\""));
        assertTrue(csv.contains("\"incidents_by_category\",\"IAM\",\"1\""));
        assertTrue(csv.contains("\"trend_events\",\"2024-03-11T10:15Z\",\"1\""));
        assertTrue(csv.contains("\"trend_incidents\",\"2024-03-11T10:40Z\",\"1\""));
    }

    @Test
    void detailExportsAreQuotedAndProtectAgainstSpreadsheetFormulas() {
        String alerts = reports.csv("alerts", window());
        assertTrue(alerts.startsWith("alertId,createdAt,ruleId,severity,status,entityKey,reason"));
        assertTrue(alerts.contains("\"'=1+1 dangerous text\""));
        assertFalse(alerts.contains("Outside reporting range"));
        String incidents = reports.csv("incidents", window());
        assertTrue(incidents.contains("\"'=HYPERLINK(\"\"https://example.test\"\")\""));
        assertTrue(incidents.contains("\"Closed case\""));
    }

    @Test
    void periodChoicesAndBadInputsAreValidated() {
        assertEquals(5, reports.range("1h", null, null).bucketMinutes());
        assertEquals(60, reports.range("24h", null, null).bucketMinutes());
        assertEquals(1_440, reports.range("7d", null, null).bucketMinutes());
        assertEquals(1_440, reports.range("30d", null, null).bucketMinutes());
        assertEquals("custom", reports.range("24h", FROM, TO).period());
        assertEquals(ZoneOffset.UTC, reports.range("7d", FROM.withOffsetSameInstant(ZoneOffset.ofHours(-6)), TO)
                .from().getOffset());
        invalid(() -> reports.range("yesterday", null, null));
        invalid(() -> reports.range("24h", FROM, null));
        invalid(() -> reports.range("24h", TO, FROM));
        invalid(() -> reports.range("24h", FROM, FROM));
        invalid(() -> reports.range("24h", FROM, FROM.plusDays(367)));
        invalid(() -> reports.csv("super-secret", window()));
    }

    @Test
    void reportsNeverModifyStoredEvidence() {
        int before = jdbc.queryForObject("SELECT count(*) FROM alert", Integer.class);
        reports.summary(window());
        reports.csv("summary", window());
        reports.csv("alerts", window());
        reports.csv("incidents", window());
        assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM alert", Integer.class).intValue());
    }

    private ReportingService.Range window() {
        return reports.range("24h", FROM, TO);
    }

    // Fixtures for reporting totals, category counts, and trends
    private long event(long batch, long source, String category, String quality, OffsetDateTime occurred,
                       OffsetDateTime received) {
        String hash = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        return jdbc.queryForObject("""
                INSERT INTO event(batch_id, source_id, occurred_at, received_at, time_quality,
                                  category, event_type, outcome, raw_json, fingerprint)
                VALUES (?, ?, ?, ?, ?, ?, 'login', 'failed', '{}'::jsonb, ?) RETURNING event_id
                """, Long.class, batch, source, occurred, received, quality, category, hash);
    }

    private long alert(String rule, String severity, String status, String reason, OffsetDateTime created) {
        return jdbc.queryForObject("""
                INSERT INTO alert(rule_id, created_at, severity, status, reason, entity_key, match_key)
                VALUES (?, ?, ?, ?, ?, 'test_account', ?) RETURNING alert_id
                """, Long.class, rule, created, severity, status, reason, UUID.randomUUID().toString());
    }

    private long incident(long actor, String status, String title, OffsetDateTime created) {
        return jdbc.queryForObject("""
                INSERT INTO incident(title, severity, status, created_by, created_at, updated_at, resolution)
                VALUES (?, 'HIGH', ?, ?, ?, ?, ?) RETURNING incident_id
                """, Long.class, title, status, actor, created, created,
                "CLOSED".equals(status) ? "Investigated and closed" : null);
    }

    private void invalid(org.junit.jupiter.api.function.Executable action) {
        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class, action).getStatusCode());
    }
}
