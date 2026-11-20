package edu.shsu.minisiem.administration;

import edu.shsu.minisiem.administration.service.AuditService;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class BackupTest {
    @Autowired BackupService backupService;
    @Autowired UserAdminService users;
    @Autowired JdbcTemplate jdbc;

    @MockitoBean AuditService auditService;

    // Verify the backup file and successful job record
    @Test
    void createsBackupAndMarksJobSucceeded() throws Exception {
        String username = "backup_test_" + UUID.randomUUID().toString().replace("-", "");
        var actor = users.create(new UserAdminService.NewUser(
                username, "ANALYST", "temporary-test-password"));

        var result = backupService.backup(actor.userId(), actor.username(), "Before demo");

        Path repoRoot = Path.of("..").toAbsolutePath().normalize();
        Path dump = repoRoot.resolve(result.fileId()).normalize();
        Path checksumFile = dump.resolveSibling(dump.getFileName() + ".sha256");

        try {
            assertEquals("SUCCEEDED", result.status());
            assertTrue(dump.getFileName().toString().endsWith("-Before-demo.dump"));
            assertTrue(Files.isRegularFile(dump), "backup dump should exist");
            assertTrue(Files.isRegularFile(checksumFile), "checksum sidecar should exist");
            assertTrue(backupService.listBackups().contains(new BackupService.StoredBackup(dump.getFileName().toString())),
                    "the newly created backup should appear in the restore picker");

            String actualHash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(dump)));
            assertEquals(actualHash, result.checksum());

            String jobStatus = jdbc.queryForObject(
                    "SELECT status FROM backup_job WHERE job_id = ?",
                    String.class, result.jobId());
            assertEquals("SUCCEEDED", jobStatus);

            verify(auditService).logAction(
                    eq(actor.userId()), eq(actor.username()), eq("BACKUP"), eq("BACKUP_JOB"),
                    eq(Long.toString(result.jobId())), any(OffsetDateTime.class),
                    eq("SUCCESS"), isNull());
        } finally {
            Files.deleteIfExists(checksumFile);
            Files.deleteIfExists(dump);
        }
    }
}
