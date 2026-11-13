package edu.shsu.minisiem.administration;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Manages SIEM logins (app_user), NOT the employees mentioned in uploaded logs. */
@Service
public class UserAdminService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    public UserAdminService(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    public record UserView(long userId, String username, String role, boolean active,
                           OffsetDateTime createdAt, int rowVersion) { }
    public record UserList(List<UserView> users, long total) { }
    public record NewUser(String username, String role, String password) { }
    public record UserEdit(Integer expectedVersion, String role, Boolean active, String password) { }

    private UserView map(java.sql.ResultSet rs, int ignored) throws java.sql.SQLException {
        return new UserView(rs.getLong("user_id"), rs.getString("username"), rs.getString("role"),
                rs.getBoolean("active"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getInt("row_version"));
    }

    public UserList list(int page, int size) {
        int offset = AdminChecks.offset(page, size);
        return new UserList(jdbc.query("SELECT * FROM app_user ORDER BY user_id LIMIT ? OFFSET ?",
                this::map, size, offset),
                jdbc.queryForObject("SELECT count(*) FROM app_user", Long.class));
    }

    public UserView get(long id) {
        return jdbc.query("SELECT * FROM app_user WHERE user_id=?", this::map, id)
                .stream().findFirst().orElseThrow(() -> AdminChecks.missing("User"));
    }

    @Transactional
    public UserView create(NewUser input) {
        if (input == null) { AdminChecks.bad("Provide a user"); }
        String name = username(input.username());
        String role = role(input.role());
        String hash = encoder.encode(password(input.password()));
        try {
            Long id = jdbc.queryForObject("""
                    INSERT INTO app_user(username,role) VALUES (?,?) RETURNING user_id
                    """, Long.class, name, role);
            jdbc.update("INSERT INTO user_credential(user_id,password_hash) VALUES (?,?)", id, hash);
            return get(id);
        } catch (DataIntegrityViolationException duplicate) {
            throw AdminChecks.conflict("Username already exists");
        }
    }

    @Transactional
    public UserView edit(long id, UserEdit input, long actorId) {
        if (input == null || input.expectedVersion() == null || input.expectedVersion() < 1) {
            AdminChecks.bad("expectedVersion is required");
        }
        if (input.role() == null && input.active() == null && input.password() == null) {
            AdminChecks.bad("Choose a role, active status, or password to change");
        }
        // Fixed a bug here where two admins could each disable the other after
        // counting the same two active admins. Lock existing admin rows first.
        lockAdmins();
        UserView before = locked(id);
        if (before.rowVersion() != input.expectedVersion()) throw AdminChecks.conflict("User changed; reload and retry");
        String newRole = input.role() == null ? before.role() : role(input.role());
        boolean newActive = input.active() == null ? before.active() : input.active();
        if (id == actorId && (!newActive || !"ADMIN".equals(newRole))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You cannot remove your own administrator access");
        }
        if (before.active() && "ADMIN".equals(before.role())
                && (!newActive || !"ADMIN".equals(newRole)) && activeAdminCount() <= 1) {
            throw AdminChecks.conflict("At least one active administrator is required");
        }
        String hash = input.password() == null ? null : encoder.encode(password(input.password()));
        int updated = jdbc.update("""
                UPDATE app_user SET role=?, active=?, row_version=row_version+1
                WHERE user_id=? AND row_version=?
                """, newRole, newActive, id, before.rowVersion());
        if (updated == 0) throw AdminChecks.conflict("User changed; reload and retry");
        if (hash != null) {
            jdbc.update("""
                    INSERT INTO user_credential(user_id,password_hash) VALUES (?,?)
                    ON CONFLICT (user_id) DO UPDATE SET password_hash=EXCLUDED.password_hash,
                    hash_updated_at=CURRENT_TIMESTAMP
                    """, id, hash);
        }
        return get(id);
    }

    @Transactional
    public UserView delete(long id, int expectedVersion, long actorId) {
        if (expectedVersion < 1) AdminChecks.bad("expectedVersion is required");
        lockAdmins();
        UserView before = locked(id);
        if (before.rowVersion() != expectedVersion) throw AdminChecks.conflict("User changed; reload and retry");
        if (id == actorId) throw AdminChecks.conflict("You cannot delete your own account");
        if (before.active() && "ADMIN".equals(before.role()) && activeAdminCount() <= 1) {
            throw AdminChecks.conflict("At least one active administrator is required");
        }
        try {
            jdbc.update("DELETE FROM user_credential WHERE user_id=?", id);
            // Historical audit/import/incident FKs use RESTRICT and protect used accounts.
            jdbc.update("DELETE FROM app_user WHERE user_id=?", id);
        } catch (DataIntegrityViolationException referenced) {
            throw AdminChecks.conflict("This user has history; deactivate the account instead");
        }
        return before;
    }

    private void lockAdmins() {
        jdbc.queryForList("""
                SELECT user_id FROM app_user WHERE role='ADMIN' AND active=true
                ORDER BY user_id FOR UPDATE
                """, Long.class);
    }

    private int activeAdminCount() {
        return jdbc.queryForObject("SELECT count(*) FROM app_user WHERE role='ADMIN' AND active=true", Integer.class);
    }

    private UserView locked(long id) {
        return jdbc.query("SELECT * FROM app_user WHERE user_id=? FOR UPDATE", this::map, id)
                .stream().findFirst().orElseThrow(() -> AdminChecks.missing("User"));
    }

    private static String username(String value) {
        String name = AdminChecks.text(value, "username", 100);
        if (name.chars().anyMatch(Character::isWhitespace)) AdminChecks.bad("Username cannot contain spaces");
        return name;
    }

    private static String role(String role) {
        if (!"ADMIN".equals(role) && !"ANALYST".equals(role)) AdminChecks.bad("Role must be ADMIN or ANALYST");
        return role;
    }

    private static String password(String password) {
        // BCrypt only uses the first 72 bytes. Reject longer passwords instead of
        // silently ignoring part of something the user thought was their password.
        if (password == null || password.isBlank() || password.length() < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            AdminChecks.bad("Password must have at least 12 characters and at most 72 UTF-8 bytes");
        }
        return password;
    }
}
