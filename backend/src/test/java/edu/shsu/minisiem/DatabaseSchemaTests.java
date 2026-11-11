package edu.shsu.minisiem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/** Integration tests: run against the local Compose PostgreSQL database. */
@SpringBootTest
class DatabaseSchemaTests {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void allCoreTablesExist() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_name IN "
                        + "('app_user','user_credential','source','account',"
                        + "'account_context_revision','import_batch','rejected_record',"
                        + "'event','rule','rule_setting','alert','alert_event',"
                        + "'incident','incident_alert','incident_note','audit_entry','backup_job')",
                Integer.class);
        assertEquals(17, count);
    }

    @Test
    void detectionRuleCatalogHasEveryRequiredRule() {
        List<String> rules = jdbc.queryForList("SELECT rule_id FROM rule ORDER BY rule_id", String.class);
        assertEquals(8, rules.size());
        for (int number = 1; number <= 8; number++) {
            assertTrue(rules.contains("DET-%02d".formatted(number)));
        }
    }

    @Test
    void allMigrationsHaveBeenApplied() {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE success", Integer.class);
        assertEquals(4, count);
    }
}
