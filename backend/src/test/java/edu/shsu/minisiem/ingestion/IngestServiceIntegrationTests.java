package edu.shsu.minisiem.ingestion;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the local PostgreSQL database from docs/database-quickstart.md. */
@SpringBootTest
@Transactional
class IngestServiceIntegrationTests {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private IngestService service;

    @Test
    void savesRowsRejectsInvalidInputAndSkipsDuplicates() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String user = "ingest_test_" + suffix;
        jdbc.update("INSERT INTO app_user(username, role) VALUES (?, 'ADMIN')", user);
        long sourceId = jdbc.queryForObject("INSERT INTO source(name, category) VALUES (?, 'IAM') RETURNING source_id", Long.class, "test_iam_" + suffix);
        long accountId = jdbc.queryForObject("INSERT INTO account(account_key) VALUES (?) RETURNING account_id", Long.class, "acct_" + suffix);
        long revisionId = jdbc.queryForObject("""
                INSERT INTO account_context_revision(account_id, revision_no, status, effective_at)
                VALUES (?, 1, 'TERMINATED', CAST(? AS timestamptz)) RETURNING revision_id
                """, Long.class, accountId, "2026-10-01T00:00:00Z");
        String valid = "{\"event_type\":\"login\",\"outcome\":\"failed\",\"account_key\":\"acct_" + suffix + "\",\"timestamp\":\"2026-11-09T12:00:00Z\"}";
        String input = valid + "\n" + "not json" + "\n" + valid + "\n";
        IngestSummary first = service.ingest(sourceId, user, stream(input));
        assertEquals(1, first.accepted());
        assertEquals(1, first.rejected());
        assertEquals(2, first.rejectedRows().getFirst().rowNumber());
        assertEquals("Invalid JSON", first.rejectedRows().getFirst().reason());
        assertEquals(1, first.duplicates());
        assertEquals("COMPLETED", first.detectionStatus());
        assertEquals(1, first.alerts()); // DET-03: the account was terminated
        assertEquals("COMPLETED", jdbc.queryForObject("SELECT status FROM import_batch WHERE batch_id=?", String.class, first.batchId()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM event WHERE batch_id=?", Integer.class, first.batchId()).intValue());
        assertEquals(revisionId, jdbc.queryForObject("SELECT context_revision_id FROM event WHERE batch_id=?", Long.class, first.batchId()).longValue());
        assertEquals("Invalid JSON", jdbc.queryForObject("SELECT reason FROM rejected_record WHERE batch_id=?", String.class, first.batchId()));

        IngestSummary second = service.ingest(sourceId, user, stream(valid + "\n"));
        assertEquals(0, second.accepted());
        assertEquals(1, second.duplicates());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM event WHERE source_id=?", Integer.class, sourceId).intValue());
        assertNotEquals(first.batchId(), second.batchId());
    }

    @Test
    void requiresEnabledSourceAndActiveAdministrator() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        jdbc.update("INSERT INTO app_user(username, role) VALUES (?, 'ANALYST')", "analyst_" + suffix);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.ingest(999999999L, "analyst_" + suffix, stream("{}\n")));
    }

    private static ByteArrayInputStream stream(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
