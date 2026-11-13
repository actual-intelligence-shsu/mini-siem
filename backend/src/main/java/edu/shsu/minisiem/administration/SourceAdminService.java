package edu.shsu.minisiem.administration;

import java.util.List;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The source table tells ingestion which log adapter to use. */
@Service
public class SourceAdminService {
    private static final Set<String> CATEGORIES = Set.of(
            "IAM", "MFA", "WINDOWS", "LINUX", "FIREWALL", "WEB_GATEWAY", "NETWORK", "DNS");
    private final JdbcTemplate jdbc;

    public SourceAdminService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public record SourceView(long sourceId, String name, String category, boolean enabled) { }
    public record SourceList(List<SourceView> sources, long total) { }
    public record NewSource(String name, String category, Boolean enabled) { }
    public record SourceEdit(String name, Boolean enabled) { }

    private SourceView map(java.sql.ResultSet rs, int ignored) throws java.sql.SQLException {
        return new SourceView(rs.getLong("source_id"), rs.getString("name"),
                rs.getString("category"), rs.getBoolean("enabled"));
    }

    public SourceList list(int page, int size) {
        int offset = AdminChecks.offset(page, size);
        return new SourceList(jdbc.query("SELECT * FROM source ORDER BY source_id LIMIT ? OFFSET ?",
                this::map, size, offset), jdbc.queryForObject("SELECT count(*) FROM source", Long.class));
    }

    public SourceView get(long id) {
        return jdbc.query("SELECT * FROM source WHERE source_id=?", this::map, id)
                .stream().findFirst().orElseThrow(() -> AdminChecks.missing("Source"));
    }

    @Transactional
    public SourceView create(NewSource input) {
        if (input == null) AdminChecks.bad("Provide a source");
        String name = AdminChecks.text(input.name(), "name", 100);
        String category = category(input.category());
        boolean enabled = input.enabled() == null || input.enabled();
        try {
            Long id = jdbc.queryForObject("""
                    INSERT INTO source(name,category,enabled) VALUES (?,?,?) RETURNING source_id
                    """, Long.class, name, category, enabled);
            return get(id);
        } catch (DataIntegrityViolationException duplicate) {
            throw AdminChecks.conflict("Source name already exists");
        }
    }

    @Transactional
    public SourceView edit(long id, SourceEdit input) {
        if (input == null || (input.name() == null && input.enabled() == null)) {
            AdminChecks.bad("Choose a name or enabled status to change");
        }
        SourceView before = jdbc.query("SELECT * FROM source WHERE source_id=? FOR UPDATE", this::map, id)
                .stream().findFirst().orElseThrow(() -> AdminChecks.missing("Source"));
        String name = input.name() == null ? before.name() : AdminChecks.text(input.name(), "name", 100);
        boolean enabled = input.enabled() == null ? before.enabled() : input.enabled();
        try {
            jdbc.update("UPDATE source SET name=?, enabled=? WHERE source_id=?", name, enabled, id);
        } catch (DataIntegrityViolationException duplicate) {
            throw AdminChecks.conflict("Source name already exists");
        }
        // Category does not change: old events are tied to their original source.
        return get(id);
    }

    private String category(String value) {
        if (value == null || !CATEGORIES.contains(value)) {
            AdminChecks.bad("Category must be IAM, MFA, WINDOWS, LINUX, FIREWALL, WEB_GATEWAY, NETWORK, or DNS");
        }
        return value;
    }
}
