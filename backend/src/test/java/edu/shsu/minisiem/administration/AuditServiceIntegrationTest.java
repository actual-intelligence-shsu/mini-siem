package edu.shsu.minisiem.administration;

import edu.shsu.minisiem.administration.repository.AuditRepository;
import edu.shsu.minisiem.administration.service.AuditService;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

/** William's original save-audit-row test, made to verify a real PostgreSQL commit. */
@SpringBootTest
class AuditServiceIntegrationTest {
    @Autowired private AuditService auditService;
    @Autowired private AuditRepository auditRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JsonMapper json;

    @Test
    void testLogActionSuccessfullySavesAuditEntry() {
        String username = "audit_admin_" + UUID.randomUUID().toString().substring(0, 8);
        long userId = jdbc.queryForObject(
                "INSERT INTO app_user(username, role) VALUES (?, 'ADMIN') RETURNING user_id",
                Long.class, username);
        try {
            OffsetDateTime when = OffsetDateTime.now(ZoneOffset.UTC).withNano(0);
            auditService.logAction(userId, username, "CONFIG_UPDATE", "RuleSetting",
                    "DET-01", when, "SUCCESS", "{\"setting\":\"threshold\",\"value\":5}");
            var saved = auditRepository.findAll().stream()
                    .filter(a -> username.equals(a.getActorNameAtTime()))
                    .findFirst().orElseThrow();
            assertNotNull(saved.getAuditId());
            assertEquals(userId, saved.getActorUserId());
            assertEquals("CONFIG_UPDATE", saved.getAction());
            assertEquals("RuleSetting", saved.getTargetType());
            assertEquals("DET-01", saved.getTargetId());
            assertEquals(when.toInstant(), saved.getOccurredAt().toInstant());
            assertEquals("SUCCESS", saved.getOutcome());
            assertEquals(5, json.readTree(saved.getDetailsJson()).path("value").asInt());
            assertEquals("object", jdbc.queryForObject(
                    "SELECT jsonb_typeof(details_json) FROM audit_entry WHERE audit_id=?",
                    String.class, saved.getAuditId()));
            // Flyway V4 prevents editing historical audit evidence.
            assertThrows(DataAccessException.class, () -> jdbc.update(
                    "UPDATE audit_entry SET action='TAMPERED' WHERE audit_id=?", saved.getAuditId()));
        } finally {
            jdbc.update("DELETE FROM audit_entry WHERE actor_user_id=?", userId);
            jdbc.update("DELETE FROM app_user WHERE user_id=?", userId);
        }
    }

    @Test
    void failedLoginCanBeLoggedWithoutAnExistingUserId() {
        String missing = "nonexistent_" + UUID.randomUUID().toString().substring(0, 8);
        try {
            auditService.logAction(null, missing, "LOGIN", "SESSION", "login", null, "FAILURE", null);
            var row = auditRepository.findAll().stream()
                    .filter(a -> missing.equals(a.getActorNameAtTime()))
                    .findFirst().orElseThrow();
            assertNull(row.getActorUserId());
            assertEquals("FAILURE", row.getOutcome());
        } finally {
            jdbc.update("DELETE FROM audit_entry WHERE actor_name_at_time=?", missing);
        }
    }

    @Test
    void rejectsNonObjectJsonBeforeWritingToDatabase() {
        assertThrows(IllegalArgumentException.class, () -> auditService.logAction(
                null, "unknown", "LOGIN", "SESSION", "login", null, "FAILURE", "[1,2]"));
        assertThrows(IllegalArgumentException.class, () -> auditService.logAction(
                null, "unknown", "LOGIN", "SESSION", "login", null, "FAILURE", "not-json"));
    }
}
