package edu.shsu.minisiem.ingestion;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class EventNormalizerTests {
    private final EventNormalizer normalizer = new EventNormalizer(JsonMapper.builder().build());

    @Test
    void normalizesAllSixRequiredEventCategories() {
        assertEquals("IAM", parse("IAM", "{\"event_type\":\"login\",\"outcome\":\"failed\",\"username\":\"bbee\"}").category());
        assertEquals("MFA", parse("MFA", "{\"event_type\":\"challenge\",\"outcome\":\"denied\",\"account_key\":\"ltob\"}").category());
        assertEquals("WINDOWS", parse("WINDOWS", "{\"event_type\":\"service_start\",\"outcome\":\"success\",\"host\":\"lab-win\"}").category());
        assertEquals("LINUX", parse("LINUX", "{\"event_type\":\"sudo\",\"outcome\":\"success\",\"hostname\":\"lab-linux\"}").category());
        assertEquals("FIREWALL", parse("FIREWALL", "{\"event_type\":\"connection\",\"outcome\":\"deny\",\"src_ip\":\"203.0.113.20\",\"dst_ip\":\"192.0.2.5\"}").category());
        assertEquals("DNS", parse("DNS", "{\"event_type\":\"query\",\"outcome\":\"success\",\"domain\":\"A.Example.COM\"}").category());
    }

    @Test
    void preservesMissingOrBadTimesWithoutInventingAnEventTime() {
        NormalizedEvent missing = parse("IAM", "{\"event_type\":\"login\",\"outcome\":\"failure\",\"account_key\":\"bbee\"}");
        assertNull(missing.occurredAt());
        assertEquals("UNKNOWN", missing.timeQuality());
        NormalizedEvent invalid = parse("IAM", "{\"event_type\":\"login\",\"outcome\":\"failure\",\"account_key\":\"bbee\",\"timestamp\":\"yesterday\"}");
        assertNull(invalid.occurredAt());
        assertEquals("UNKNOWN", invalid.timeQuality());
        NormalizedEvent valid = parse("IAM", "{\"event_type\":\"login\",\"outcome\":\"success\",\"account_key\":\"bbee\",\"timestamp\":\"2026-11-09T13:00:00-06:00\"}");
        assertEquals("2026-11-09T19:00:00Z", valid.occurredAt().toString());
        assertEquals("ORIGINAL", valid.timeQuality());
    }

    @Test
    void exactRecordDuplicatesGetTheSameFingerprintRegardlessOfKeyOrder() {
        var first = parse("IAM", "{\"event_type\":\"LOGIN\",\"outcome\":\"FAILURE\",\"account_key\":\"bbee\"}");
        var reordered = parse("IAM", "{\"account_key\":\"bbee\",\"outcome\":\"FAILURE\",\"event_type\":\"LOGIN\"}");
        assertEquals(first.fingerprint(), reordered.fingerprint());
        assertNotEquals(first.fingerprint(), normalizer.normalize("{\"event_type\":\"LOGIN\",\"outcome\":\"FAILURE\",\"account_key\":\"bbee\"}", "IAM", 12).fingerprint());
    }

    @Test
    void rejectsBadInputWithClearReasons() {
        assertTrue(assertThrows(InvalidRecordException.class, () -> parse("IAM", "garbage")).getMessage().contains("JSON"));
        assertTrue(assertThrows(InvalidRecordException.class, () -> parse("IAM", "{\"outcome\":\"SUCCESS\",\"account_key\":\"bbee\"}")).getMessage().contains("event_type"));
        assertTrue(assertThrows(InvalidRecordException.class, () -> parse("DNS", "{\"event_type\":\"query\",\"outcome\":\"success\"}")).getMessage().contains("domain"));
        assertTrue(assertThrows(InvalidRecordException.class, () -> parse("FIREWALL", "{\"event_type\":\"connection\",\"outcome\":\"deny\",\"src_ip\":\"bad-ip\",\"dst_ip\":\"192.0.2.3\"}")).getMessage().contains("src_ip"));
        assertTrue(assertThrows(InvalidRecordException.class, () -> parse("IAM", "{\"event_type\":\"login\",\"outcome\":\"success\",\"account_key\":\"bbee\",\"dst_port\":65536}")).getMessage().contains("dst_port"));
    }

    private NormalizedEvent parse(String category, String row) {
        return normalizer.normalize(row, category, 11);
    }
}
