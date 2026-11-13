package edu.shsu.minisiem.administration;

import static org.junit.jupiter.api.Assertions.*;

import edu.shsu.minisiem.access.AuthService;
import edu.shsu.minisiem.ingestion.IngestService;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Real PostgreSQL checks for user/source/context administration. Changes roll back. */
@SpringBootTest
@Transactional
class AdminManagementIntegrationTests {
    @Autowired UserAdminService users;
    @Autowired SourceAdminService sources;
    @Autowired ContextService context;
    @Autowired JdbcTemplate jdbc;
    @Autowired AuthService auth;
    @Autowired IngestService ingestion;

    private static String unique() { return UUID.randomUUID().toString().substring(0, 8); }
    private static OffsetDateTime date(String value) { return OffsetDateTime.parse(value); }

    @Test
    void newUserGetsHashedPasswordAndSupportsOptimisticEdits() {
        String name = "managed_" + unique();
        var made = users.create(new UserAdminService.NewUser(name, "ANALYST", "class-demo-password"));
        assertEquals(1, made.rowVersion());
        assertEquals("ANALYST", auth.authenticate(name, "class-demo-password").role());
        String hash = jdbc.queryForObject("SELECT password_hash FROM user_credential WHERE user_id=?",
                String.class, made.userId());
        assertNotEquals("class-demo-password", hash);
        assertTrue(hash.startsWith("$2"));
        assertEquals(name, users.get(made.userId()).username());
        var changed = users.edit(made.userId(),
                new UserAdminService.UserEdit(1, "ADMIN", null, "another-demo-password"), -1);
        assertEquals("ADMIN", changed.role());
        assertEquals(2, changed.rowVersion());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> users.edit(made.userId(),
                new UserAdminService.UserEdit(1, "ANALYST", null, null), -1)).getStatusCode().value());
    }

    @Test
    void userCanBeDeactivatedButCannotRemoveOwnAdminAccess() {
        // Keep a second admin so this test never depends on the developer's local DB.
        users.create(new UserAdminService.NewUser("keeper_" + unique(),
                "ADMIN", "class-demo-password"));
        String name = "admin_" + unique();
        var made = users.create(new UserAdminService.NewUser(name, "ADMIN", "class-demo-password"));
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> users.edit(made.userId(),
                new UserAdminService.UserEdit(1, "ANALYST", null, null), made.userId()))
                .getStatusCode().value());
        var changed = users.edit(made.userId(), new UserAdminService.UserEdit(1, null, false, null), -1);
        assertFalse(changed.active());
        assertEquals(2, changed.rowVersion());
    }

    @Test
    void unusedUserCanBeDeletedWithoutLeavingCredentialsBehind() {
        var made = users.create(new UserAdminService.NewUser("unused_" + unique(),
                "ANALYST", "class-demo-password"));
        assertEquals(made.userId(), users.delete(made.userId(), made.rowVersion(), -1).userId());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM app_user WHERE user_id=?",
                Integer.class, made.userId()));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM user_credential WHERE user_id=?",
                Integer.class, made.userId()));
    }

    @Test
    void aUserWithHistoricalAuditReferencesCannotBeDeleted() {
        var made = users.create(new UserAdminService.NewUser("used_" + unique(),
                "ANALYST", "class-demo-password"));
        jdbc.update("""
                INSERT INTO audit_entry(actor_user_id,actor_name_at_time,action,target_type,target_id,outcome)
                VALUES (?,?, 'TEST', 'USER', ?, 'SUCCESS')
                """, made.userId(), made.username(), Long.toString(made.userId()));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> users.delete(made.userId(), made.rowVersion(), -1)).getStatusCode().value());
        // Test transaction rolls back here, including the intentionally failed DELETE.
    }

    @Test
    void sourceMustHaveAnIngestionCategoryAndKeepsThatCategory() {
        var source = sources.create(new SourceAdminService.NewSource("test_" + unique(), "FIREWALL", true));
        assertEquals("FIREWALL", source.category());
        assertEquals(source.name(), sources.get(source.sourceId()).name());
        var off = sources.edit(source.sourceId(), new SourceAdminService.SourceEdit("renamed_" + unique(), false));
        assertFalse(off.enabled());
        assertEquals("FIREWALL", off.category());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> sources.create(
                new SourceAdminService.NewSource("invalid_" + unique(), "TOTALLY_NOT_A_LOG", true)))
                .getStatusCode().value());
    }

    @Test
    void manualContextEditAppendsHistoryAndRejectsStaleVersions() {
        String key = "history_" + unique();
        var first = context.create(new ContextService.ContextInput(key, "ACTIVE", "IT", true,
                date("2025-01-01T00:00:00Z")));
        assertEquals(1, first.rowVersion());
        var second = context.edit(first.accountId(), new ContextService.ContextEdit(
                1, "TERMINATED", "IT", false, date("2026-01-01T00:00:00Z")));
        assertEquals(2, second.rowVersion());
        assertEquals(2, context.history(first.accountId()).size());
        assertEquals("ACTIVE", context.history(first.accountId()).get(1).status());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> context.edit(first.accountId(),
                new ContextService.ContextEdit(1, "INACTIVE", "IT", false,
                        date("2026-06-01T00:00:00Z")))).getStatusCode().value());
    }

    @Test
    void badCsvRowsAreExplainedAndReuploadDoesNotDuplicateRevisions() throws Exception {
        String key = "csv_" + unique();
        String csv = "\uFEFFaccount_key,status,department,privileged,effective_at\n"
                + key + ",ACTIVE,\"Research, Dev\",TRUE,2026-01-01T00:00:00Z\n"
                + "oops,ACTIVE,IT,MAYBE,2026-01-01T00:00:00Z\n"
                + "badtime,TERMINATED,HR,FALSE,not-a-date\n";
        var first = context.importCsv(bytes(csv));
        assertEquals(1, first.added());
        assertEquals(2, first.rejected());
        assertEquals(2, first.rejectedRows().size());
        assertEquals("Research, Dev", jdbc.queryForObject("""
                SELECT department FROM account_context_revision r JOIN account a USING (account_id)
                WHERE a.account_key=?
                """, String.class, key));
        var repeat = context.importCsv(bytes(csv));
        assertEquals(0, repeat.added());
        assertEquals(1, repeat.unchanged());
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM account_context_revision r JOIN account a USING (account_id)
                WHERE a.account_key=?
                """, Integer.class, key));
    }

    @Test
    void bradysOriginalTwentyFiveAccountsImportAndCanBeUsedForDet03() throws Exception {
        Path sample = Path.of("..", "sample-data", "Test Account Records.csv");
        if (!Files.exists(sample)) sample = Path.of("sample-data", "Test Account Records.csv");
        // Add a temporary prefix so tests also pass when somebody has already
        // imported Brady's actual accounts into their local demo database.
        String prefix = "brady_test_" + unique() + "_";
        String[] rows = Files.readString(sample, StandardCharsets.UTF_8).split("\\R");
        StringBuilder csv = new StringBuilder(rows[0]).append('\n');
        for (int i = 1; i < rows.length; i++) {
            if (!rows[i].isBlank()) csv.append(prefix).append(rows[i]).append('\n');
        }
        var result = context.importCsv(bytes(csv.toString()));
        assertEquals(25, result.added());
        assertEquals(0, result.rejected());
        assertEquals("TERMINATED", jdbc.queryForObject("""
                SELECT r.status FROM account a JOIN account_context_revision r USING (account_id)
                 WHERE a.account_key=?
                """, String.class, prefix + "bbee"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM account WHERE account_key=?",
                Integer.class, prefix + "Ui_backup"));
    }

    @Test
    void importedTerminatedContextLinksToNewEventsAndCreatesDet03Alert() throws Exception {
        String account = "det03_context_" + unique();
        String admin = "det03_admin_" + unique();
        users.create(new UserAdminService.NewUser(admin, "ADMIN", "class-demo-password"));
        long sourceId = sources.create(new SourceAdminService.NewSource("det03_" + unique(), "IAM", true))
                .sourceId();
        String csv = "account_key,status,department,privileged,effective_at\n"
                + account + ",TERMINATED,Engineering,FALSE,2025-10-01T17:00:00Z\n";
        assertEquals(1, context.importCsv(bytes(csv)).added());
        String logs = "{\"timestamp\":\"2026-11-10T12:00:00Z\",\"event_type\":\"login\","
                + "\"outcome\":\"success\",\"account_key\":\"" + account + "\"}\n";
        var batch = ingestion.ingest(sourceId, admin, bytes(logs));
        assertEquals(1, batch.accepted());
        assertEquals(1, batch.alerts());
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM alert WHERE rule_id='DET-03' AND entity_key=?
                """, Integer.class, account));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM event WHERE batch_id=?
                  AND account_id IS NOT NULL AND context_revision_id IS NOT NULL
                """, Integer.class, batch.batchId()));
    }

    @Test
    void invalidAndOutOfOrderContextDoNotOverwriteHistory() {
        String key = "ordered_" + unique();
        var original = context.create(new ContextService.ContextInput(key, "ACTIVE", "IT", false,
                date("2026-01-01T00:00:00Z")));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> context.create(new ContextService.ContextInput(key, "INACTIVE", "IT", false,
                        date("2025-01-01T00:00:00Z")))).getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> context.create(new ContextService.ContextInput("missing_" + unique(), null,
                        "IT", false, date("2026-01-01T00:00:00Z")))).getStatusCode().value());
        assertEquals(1, context.history(original.accountId()).size());
    }

    private static ByteArrayInputStream bytes(String input) {
        return new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8));
    }
}
