package edu.shsu.minisiem.detection;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Positive, below-threshold and time-boundary examples for DET-01 through DET-08. */
class DetectionRulesTests {
    private static final Instant T = Instant.parse("2026-11-01T12:00:00Z");

    private static DetectionRules.Config config(String rule, Map<String, Object> settings) {
        String severity = switch (rule) {
            case "DET-03", "DET-04" -> "HIGH";
            case "DET-08" -> "LOW";
            default -> "MEDIUM";
        };
        return new DetectionRules.Config(rule, severity, true, settings, Map.of());
    }

    private static DetectionRules.Event event(long id, long seconds, String category,
                                               String type, String outcome, String account,
                                               String srcIp, String dstIp, Integer port,
                                               String domain, String base) {
        return new DetectionRules.Event(id, 1L, 7L, category, type, outcome, account,
                "server01", srcIp, dstIp, port, domain, base,
                T.plusSeconds(seconds), "ORIGINAL");
    }

    private static List<DetectionRules.Match> eval(DetectionRules.Config cfg, List<DetectionRules.Event> events) {
        return DetectionRules.evaluate(cfg, events, Map.of());
    }

    @Test void det01RequiresFiveFailuresInTenMinutesAndRejectsOutsideBoundary() {
        var cfg = config("DET-01", Map.of("min_failed_logins", 5, "window_seconds", 600));
        var events = new ArrayList<DetectionRules.Event>();
        for (int i = 0; i < 4; i++) events.add(event(i + 1, i * 100, "IAM", "LOGIN", "FAILURE", "alice", null, null, null, null, null));
        assertTrue(eval(cfg, events).isEmpty());
        events.add(event(5, 600, "IAM", "LOGIN", "FAILURE", "alice", null, null, null, null, null));
        var matches = eval(cfg, events);
        assertEquals(1, matches.size());
        assertEquals(5, matches.getFirst().evidence().size());
        assertEquals("MEDIUM", matches.getFirst().severity());
        events.set(4, event(5, 601, "IAM", "LOGIN", "FAILURE", "alice", null, null, null, null, null));
        assertTrue(eval(cfg, events).isEmpty());
    }

    @Test void det02DenialBurstThenApprovalRaisesSeverity() {
        var cfg = config("DET-02", Map.of("min_denials", 3, "window_seconds", 300,
                "approval_lookahead_seconds", 300));
        var events = new ArrayList<DetectionRules.Event>();
        events.add(event(1, 0, "MFA", "MFA_CHALLENGE", "DENY", "alice", null, null, null, null, null));
        events.add(event(2, 60, "MFA", "MFA_CHALLENGE", "DENY", "alice", null, null, null, null, null));
        assertTrue(eval(cfg, events).isEmpty());
        events.add(event(3, 120, "MFA", "MFA_CHALLENGE", "DENY", "alice", null, null, null, null, null));
        assertEquals("MEDIUM", eval(cfg, events).getFirst().severity());
        events.add(event(4, 420, "MFA", "MFA_CHALLENGE", "APPROVE", "alice", null, null, null, null, null));
        assertEquals("HIGH", eval(cfg, events).getFirst().severity());
        assertEquals(4, eval(cfg, events).getFirst().evidence().size());
        events.set(3, event(4, 421, "MFA", "MFA_CHALLENGE", "APPROVE", "alice", null, null, null, null, null));
        assertEquals("MEDIUM", eval(cfg, events).getFirst().severity());
    }

    @Test void det03ChecksCurrentAccountContextAndSuccessfulLoginIsCritical() {
        var cfg = config("DET-03", Map.of());
        var failure = event(1, 0, "IAM", "LOGIN", "FAILURE", "alice", null, null, null, null, null);
        var success = event(2, 5, "IAM", "LOGIN", "SUCCESS", "alice", null, null, null, null, null);
        assertTrue(eval(cfg, List.of(failure, success)).isEmpty());
        var matches = DetectionRules.evaluate(cfg, List.of(failure, success),
                Map.of("alice", new DetectionRules.AccountStatus("TERMINATED", 2)));
        assertEquals(2, matches.size());
        assertEquals("HIGH", matches.get(0).severity());
        assertEquals("CRITICAL", matches.get(1).severity());
        assertEquals(2, matches.get(0).metrics().get("contextRevision"));
    }

    @Test void det04UsesExplicitPrivilegedChangeTypesOnly() {
        var cfg = config("DET-04", Map.of());
        assertTrue(eval(cfg, List.of(event(1, 0, "WINDOWS", "LOGIN", "SUCCESS", "alice", null, null, null, null, null))).isEmpty());
        assertEquals("HIGH", eval(cfg, List.of(event(2, 0, "WINDOWS", "4728", "SUCCESS", "alice", null, null, null, null, null)))
                .getFirst().severity());
    }

    @Test void det05RequiresExternalDeniedTrafficAndFivePorts() {
        var cfg = config("DET-05", Map.of("min_denials", 10, "min_distinct_ports", 5, "window_seconds", 300));
        var events = new ArrayList<DetectionRules.Event>();
        for (int i = 0; i < 9; i++) events.add(event(i + 1, i * 10, "FIREWALL", "CONNECT", "DENY", null,
                "203.0.113.8", "10.0.0.20", 1000 + i % 5, null, null));
        assertTrue(eval(cfg, events).isEmpty());
        events.add(event(10, 90, "FIREWALL", "CONNECT", "DENY", null, "203.0.113.8", "10.0.0.20", 1000, null, null));
        assertEquals(1, eval(cfg, events).size());
        assertEquals(5L, eval(cfg, events).getFirst().metrics().get("distinctPorts"));
        var internalSource = new ArrayList<>(events);
        internalSource.set(9, event(10, 90, "FIREWALL", "CONNECT", "DENY", null, "10.3.2.1", "10.0.0.20", 1000, null, null));
        assertTrue(eval(cfg, internalSource).isEmpty());
    }

    @Test void det06ExcludesApprovedPortsAndDeniedConnections() {
        var cfg = config("DET-06", Map.of("approved_outbound_ports", List.of(22, 80, 443)));
        var allowed = event(1, 0, "FIREWALL", "CONNECT", "ALLOW", null, "192.168.1.12", "8.8.8.8", 4444, null, null);
        assertEquals(1, eval(cfg, List.of(allowed)).size());
        assertTrue(eval(cfg, List.of(event(2, 0, "FIREWALL", "CONNECT", "ALLOW", null,
                "192.168.1.12", "8.8.8.8", 443, null, null))).isEmpty());
        assertTrue(eval(cfg, List.of(event(3, 0, "FIREWALL", "CONNECT", "DENY", null,
                "192.168.1.12", "8.8.8.8", 4444, null, null))).isEmpty());
    }

    @Test void det07CountsDistinctSubdomainsNotRepeatedIdenticalLookups() {
        var cfg = config("DET-07", Map.of("min_distinct_subdomains", 25, "window_seconds", 600));
        var events = new ArrayList<DetectionRules.Event>();
        for (int i = 0; i < 24; i++) events.add(event(i + 1, i * 5, "DNS", "QUERY", "SUCCESS", null,
                "192.168.0.25", null, null, "node" + i + ".example.com", "example.com"));
        assertTrue(eval(cfg, events).isEmpty());
        events.add(event(25, 125, "DNS", "QUERY", "SUCCESS", null,
                "192.168.0.25", null, null, "node0.example.com", "example.com"));
        assertTrue(eval(cfg, events).isEmpty());
        events.set(24, event(25, 125, "DNS", "QUERY", "SUCCESS", null,
                "192.168.0.25", null, null, "node24.example.com", "example.com"));
        assertEquals(1, eval(cfg, events).size());
        assertEquals(25L, eval(cfg, events).getFirst().metrics().get("distinctSubdomains"));
    }

    @Test void det08NeedsSixPreviousPeriodsAndTenEventsAtTwiceBaseline() {
        var cfg = config("DET-08", Map.of("bucket_seconds", 3600, "baseline_periods", 6,
                "minimum_current_count", 10, "minimum_ratio", 2));
        var events = new ArrayList<DetectionRules.Event>();
        for (int i = 1; i <= 6; i++) events.add(event(i, -i * 3600L, "IAM", "LOGIN", "SUCCESS", "alice", null, null, null, null, null));
        for (int i = 0; i < 9; i++) events.add(event(100 + i, i, "IAM", "LOGIN", "SUCCESS", "alice", null, null, null, null, null));
        assertTrue(eval(cfg, events).isEmpty());
        events.add(event(200, 9, "IAM", "LOGIN", "SUCCESS", "alice", null, null, null, null, null));
        assertEquals(1, eval(cfg, events).size());
        assertEquals(1.0, (double) eval(cfg, events).getFirst().metrics().get("baselineAverage"));
        events.remove(0);
        assertTrue(eval(cfg, events).isEmpty());
    }

    @Test void timedRulesIgnoreUnknownTimeAndDisabledRules() {
        var cfg = config("DET-01", Map.of("min_failed_logins", 1, "window_seconds", 600));
        var normal = event(1, 0, "IAM", "LOGIN", "FAILURE", "alice", null, null, null, null, null);
        var unknown = new DetectionRules.Event(normal.id(), normal.batchId(), normal.sourceId(), normal.category(),
                normal.type(), normal.outcome(), normal.account(), normal.host(), normal.srcIp(),
                normal.dstIp(), normal.dstPort(), normal.domain(), normal.baseDomain(), null, "UNKNOWN");
        assertTrue(eval(cfg, List.of(unknown)).isEmpty());
        assertTrue(DetectionRules.evaluate(new DetectionRules.Config(cfg.ruleId(), cfg.severity(), false,
                cfg.values(), cfg.revisions()), List.of(normal), Map.of()).isEmpty());
    }
}
