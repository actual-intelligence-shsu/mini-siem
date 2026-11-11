package edu.shsu.minisiem.access;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Checks Hudson's JPA mappings against the actual Flyway PostgreSQL tables. */
@SpringBootTest
@Transactional
class AccessDatabaseIntegrationTests {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AppUserStorage users;
    @Autowired private UserCredentialStorage credentials;
    @Autowired private AuthService auth;
    @Autowired private PasswordEncoder encoder;

    @Test
    void findsAnAdministratorAndChecksItsHashedPassword() {
        String username = "access_" + UUID.randomUUID().toString().substring(0, 8);
        long userId = jdbc.queryForObject(
                "INSERT INTO app_user(username, role) VALUES (?, 'ADMIN') RETURNING user_id",
                Long.class, username);
        jdbc.update("INSERT INTO user_credential(user_id, password_hash) VALUES (?, ?)",
                userId, encoder.encode("test-only-password"));

        AppUser stored = users.findByUsername(username);
        assertNotNull(stored);
        assertEquals(1, stored.getRowVersion().intValue());
        assertNotNull(stored.getCreatedAt());
        assertNotNull(credentials.findById(userId).orElseThrow().getHash());

        UserPrincipal principal = auth.authenticate(username, "test-only-password");
        assertEquals(username, principal.getName());
        assertEquals("ADMIN", principal.role());
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(username, "wrong"));
    }

    @Test
    void jpaUpdatesPreserveTheDatabaseRowVersion() {
        String username = "version_" + UUID.randomUUID().toString().substring(0, 8);
        long userId = jdbc.queryForObject(
                "INSERT INTO app_user(username, role) VALUES (?, 'ANALYST') RETURNING user_id",
                Long.class, username);
        AppUser stored = users.findById(userId).orElseThrow();
        assertEquals(1, stored.getRowVersion().intValue());
        stored.setRole("ADMIN");
        users.saveAndFlush(stored);
        assertEquals(2, jdbc.queryForObject(
                "SELECT row_version FROM app_user WHERE user_id=?", Integer.class, userId).intValue());
    }

    @Test
    void refusesAnInactiveDatabaseAccount() {
        String username = "inactive_" + UUID.randomUUID().toString().substring(0, 8);
        long userId = jdbc.queryForObject(
                "INSERT INTO app_user(username, role, active) VALUES (?, 'ANALYST', false) RETURNING user_id",
                Long.class, username);
        jdbc.update("INSERT INTO user_credential(user_id, password_hash) VALUES (?, ?)",
                userId, encoder.encode("test-only-password"));
        assertThrows(ResponseStatusException.class,
                () -> auth.authenticate(username, "test-only-password"));
    }
}
