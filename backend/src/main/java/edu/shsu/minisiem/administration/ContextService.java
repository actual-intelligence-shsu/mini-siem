package edu.shsu.minisiem.administration;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// "Yes I love imports, how could you tell?" - evil java language

/** Historical status/department/privilege info for accounts IN the security logs. */
@Service
public class ContextService {
    private static final int MAX_ROWS = 10_000;
    private static final int MAX_LINE = 2_000;
    private final JdbcTemplate jdbc;

    public ContextService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record ContextInput(String accountKey, String status, String department,
                               Boolean privileged, OffsetDateTime effectiveAt) { }
    public record ContextEdit(Integer expectedVersion, String status, String department,
                              Boolean privileged, OffsetDateTime effectiveAt) { }
    public record ContextView(long accountId, String accountKey, int rowVersion, int revisionNo,
                              String status, String department, boolean privileged,
                              OffsetDateTime effectiveAt) { }
    public record ContextList(List<ContextView> accounts, long total) { }
    public record RevisionView(long revisionId, int revisionNo, String status, String department,
                               boolean privileged, OffsetDateTime effectiveAt, OffsetDateTime recordedAt) { }
    public record RejectedRow(int rowNumber, String reason) { }
    public record ImportResult(int added, int updated, int unchanged, int rejected,
                               List<RejectedRow> rejectedRows) { }

    private record Account(long id, String key, int version) { }
    private record Details(String key, String status, String department, boolean privileged,
                           OffsetDateTime effectiveAt) { }
    private record WriteResult(ContextView view, boolean changed, boolean created) { }

    public ContextList list(int page, int size) {
        int offset = AdminChecks.offset(page, size);
        return new ContextList(jdbc.query("""
                SELECT a.account_id,a.account_key,a.row_version,
                       r.revision_no,r.status,r.department,r.privileged,r.effective_at
                FROM account a JOIN LATERAL (
                  SELECT * FROM account_context_revision c WHERE c.account_id=a.account_id
                  ORDER BY c.revision_no DESC LIMIT 1
                ) r ON true
                ORDER BY a.account_id LIMIT ? OFFSET ?
                """, this::map, size, offset),
                jdbc.queryForObject("SELECT count(*) FROM account a WHERE EXISTS (SELECT 1 FROM account_context_revision r WHERE r.account_id=a.account_id)", Long.class));
    }

    public ContextView get(long id) {
        return jdbc.query("""
                SELECT a.account_id,a.account_key,a.row_version,
                       r.revision_no,r.status,r.department,r.privileged,r.effective_at
                FROM account a JOIN LATERAL (
                  SELECT * FROM account_context_revision c WHERE c.account_id=a.account_id
                  ORDER BY c.revision_no DESC LIMIT 1
                ) r ON true WHERE a.account_id=?
                """, this::map, id).stream().findFirst().orElseThrow(() -> AdminChecks.missing("Account context"));
    }

    public List<RevisionView> history(long accountId) {
        get(accountId);
        return jdbc.query("""
                SELECT * FROM account_context_revision WHERE account_id=? ORDER BY revision_no DESC
                """, (rs, row) -> new RevisionView(rs.getLong("revision_id"), rs.getInt("revision_no"),
                rs.getString("status"), rs.getString("department"), rs.getBoolean("privileged"),
                rs.getObject("effective_at", OffsetDateTime.class),
                rs.getObject("recorded_at", OffsetDateTime.class)), accountId);
    }

    @Transactional
    public ContextView create(ContextInput input) {
        Details details = valid(input);
        if (findByKeyForUpdate(details.key()) != null) {
            throw AdminChecks.conflict("Account already exists; use PATCH with expectedVersion");
        }
        WriteResult result = write(details, null, null);
        if (!result.created()) throw AdminChecks.conflict("Account was created by another request; reload");
        return result.view();
    }

    @Transactional
    public ContextView edit(long id, ContextEdit input) {
        if (input == null || input.expectedVersion() == null || input.expectedVersion() < 1) {
            AdminChecks.bad("expectedVersion is required");
        }
        Account locked = findByIdForUpdate(id);
        return write(valid(new ContextInput(locked.key(), input.status(), input.department(),
                input.privileged(), input.effectiveAt())), id, input.expectedVersion()).view();
    }

    /** Accepts exactly Brady's account CSV columns; wrong rows are reported, not silently guessed. */
    @Transactional(rollbackFor = Exception.class)
    public ImportResult importCsv(InputStream stream) throws IOException {
        var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT);
        int added = 0, updated = 0, unchanged = 0, rejected = 0;
        List<RejectedRow> rejectedRows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, decoder))) {
            String header = reader.readLine();
            if (header == null) AdminChecks.bad("CSV is empty");
            if (header.startsWith("\uFEFF")) header = header.substring(1);
            if (!List.of("account_key", "status", "department", "privileged", "effective_at")
                    .equals(parseCsvLine(header))) {
                AdminChecks.bad("CSV header must be account_key,status,department,privileged,effective_at");
            }
            String line;
            int number = 1;
            while ((line = reader.readLine()) != null) {
                number++;
                if (number > MAX_ROWS + 1) AdminChecks.bad("CSV has too many rows (maximum " + MAX_ROWS + ")");
                try {
                    if (line.length() > MAX_LINE) AdminChecks.bad("Row is too long");
                    List<String> fields = parseCsvLine(line);
                    if (fields.size() != 5) AdminChecks.bad("Expected five CSV columns");
                    if (!"TRUE".equalsIgnoreCase(fields.get(3).strip())
                            && !"FALSE".equalsIgnoreCase(fields.get(3).strip())) {
                        AdminChecks.bad("privileged must be TRUE or FALSE");
                    }
                    OffsetDateTime when;
                    try {
                        when = OffsetDateTime.parse(fields.get(4).strip());
                    } catch (DateTimeParseException invalidDate) {
                        throw new org.springframework.web.server.ResponseStatusException(
                                org.springframework.http.HttpStatus.BAD_REQUEST,
                                "effective_at must have a time zone, like 2026-01-01T12:00:00Z");
                    }
                    Details details = valid(new ContextInput(fields.get(0), fields.get(1), fields.get(2),
                            Boolean.parseBoolean(fields.get(3).strip()), when));
                    WriteResult written = write(details, null, null);
                    if (!written.changed()) unchanged++;
                    else if (written.created()) added++;
                    else updated++;
                } catch (org.springframework.web.server.ResponseStatusException badRow) {
                    rejected++;
                    if (rejectedRows.size() < 50) rejectedRows.add(new RejectedRow(number, badRow.getReason()));
                }
            }
        } catch (CharacterCodingException badEncoding) {
            // Fixed a bug here where Windows files with bad UTF-8 could be half-imported.
            // Fail the whole transaction instead of guessing the missing characters.
            AdminChecks.bad("CSV is not valid UTF-8");
        }
        return new ImportResult(added, updated, unchanged, rejected, List.copyOf(rejectedRows));
    }

    private WriteResult write(Details details, Long expectedId, Integer expectedVersion) {
        Account account = expectedId == null ? findByKeyForUpdate(details.key()) : findByIdForUpdate(expectedId);
        boolean created = false;
        if (account == null) {
            // Concurrent imports cannot create two account rows for the same account_key.
            List<Long> ids = jdbc.query("""
                    INSERT INTO account(account_key) VALUES (?)
                    ON CONFLICT (account_key) DO NOTHING RETURNING account_id
                    """, (rs, row) -> rs.getLong(1), details.key());
            created = !ids.isEmpty();
            account = findByKeyForUpdate(details.key());
        }
        if (expectedVersion != null && expectedVersion != account.version()) {
            throw AdminChecks.conflict("Account context changed; reload and retry");
        }
        //identical data at the same effective time needs no new revision, a real change must be newer so the account history stays in order!
        RevisionView latest = latest(account.id());
        if (latest != null) {
            int comparison = details.effectiveAt().toInstant().compareTo(latest.effectiveAt().toInstant());
            if (comparison == 0 && details.status().equals(latest.status())
                    && java.util.Objects.equals(details.department(), latest.department())
                    && details.privileged() == latest.privileged()) {
                return new WriteResult(get(account.id()), false, false);
            }
            if (comparison <= 0) throw AdminChecks.conflict(
                    "New context must have a later effective_at (older revisions are kept)");
        }
        int revision = latest == null ? 1 : latest.revisionNo() + 1;
        jdbc.update("""
                INSERT INTO account_context_revision(account_id,revision_no,status,department,privileged,effective_at)
                VALUES (?,?,?,?,?,?)
                """, account.id(), revision, details.status(), details.department(),
                details.privileged(), details.effectiveAt());
        if (latest != null) {
            jdbc.update("UPDATE account SET row_version=row_version+1 WHERE account_id=?", account.id());
        }
        // Immutable revisions stay put even after someone changes an account's status.
        return new WriteResult(get(account.id()), true, created);
    }

    private Account findByKeyForUpdate(String key) {
        return jdbc.query("SELECT * FROM account WHERE account_key=? FOR UPDATE", (rs, row) ->
                new Account(rs.getLong("account_id"), rs.getString("account_key"),
                        rs.getInt("row_version")), key).stream().findFirst().orElse(null);
    }

    private Account findByIdForUpdate(long id) {
        return jdbc.query("SELECT * FROM account WHERE account_id=? FOR UPDATE", (rs, row) ->
                new Account(rs.getLong("account_id"), rs.getString("account_key"),
                        rs.getInt("row_version")), id).stream().findFirst()
                .orElseThrow(() -> AdminChecks.missing("Account context"));
    }

    private RevisionView latest(long accountId) {
        return jdbc.query("""
                SELECT * FROM account_context_revision WHERE account_id=?
                ORDER BY revision_no DESC LIMIT 1
                """, (rs, row) -> new RevisionView(rs.getLong("revision_id"), rs.getInt("revision_no"),
                rs.getString("status"), rs.getString("department"), rs.getBoolean("privileged"),
                rs.getObject("effective_at", OffsetDateTime.class),
                rs.getObject("recorded_at", OffsetDateTime.class)), accountId)
                .stream().findFirst().orElse(null);
    }

    private ContextView map(ResultSet rs, int ignored) throws SQLException {
        return new ContextView(rs.getLong("account_id"), rs.getString("account_key"),
                rs.getInt("row_version"), rs.getInt("revision_no"), rs.getString("status"),
                rs.getString("department"), rs.getBoolean("privileged"),
                rs.getObject("effective_at", OffsetDateTime.class));
    }

    private static Details valid(ContextInput input) {
        if (input == null || input.effectiveAt() == null || input.privileged() == null) {
            AdminChecks.bad("accountKey, status, privileged and effectiveAt are required");
        }
        String key = AdminChecks.text(input.accountKey(), "accountKey", 150);
        String status = input.status();
        if (status == null || !List.of("ACTIVE", "INACTIVE", "TERMINATED", "UNKNOWN").contains(status)) {
            AdminChecks.bad("status must be ACTIVE, INACTIVE, TERMINATED or UNKNOWN");
        }
        String department = AdminChecks.optionalText(input.department(), "department", 100);
        return new Details(key, status, department, input.privileged(), input.effectiveAt());
    }

    /** Minimal single-line CSV parser: quoted commas and doubled quotes are allowed. */
    private static List<String> parseCsvLine(String line) {
        List<String> result = new ArrayList<>();
        StringBuilder value = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < line.length() && line.charAt(i + 1) == '"') {
                    value.append('"'); i++;
                } else if (quoted) {
                    quoted = false;
                } else if (value.isEmpty()) {
                    quoted = true;
                } else {
                    AdminChecks.bad("Unexpected quote in CSV");
                }
            } else if (ch == ',' && !quoted) {
                result.add(value.toString().strip());
                value.setLength(0);
            } else if (ch == '\r' || ch == '\n') {
                AdminChecks.bad("Unexpected line break in CSV");
            } else {
                value.append(ch);
            }
        }
        if (quoted) AdminChecks.bad("Unclosed quoted CSV value");
        result.add(value.toString().strip());
        return result;
    }
}
