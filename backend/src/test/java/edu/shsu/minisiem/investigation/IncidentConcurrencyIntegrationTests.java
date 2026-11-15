package edu.shsu.minisiem.investigation;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Separate committed transactions: two editors and two note authors. */
@SpringBootTest
class IncidentConcurrencyIntegrationTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired IncidentService incidents;

    @Test
    void simultaneousEditsDoNotSilentlyOverwriteAndBothNotesSurvive() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 10);
        long actor = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?,'ANALYST') RETURNING user_id",
                Long.class, "race_" + unique);
        long alertId = jdbc.queryForObject("""
                INSERT INTO alert(rule_id,severity,reason,entity_key,match_key)
                VALUES ('DET-01','HIGH','Possible issue',?,?) RETURNING alert_id
                """, Long.class, "race_" + unique, "race_key_" + unique);
        Long id = null;
        try (var pool = Executors.newFixedThreadPool(2)) {
            id = incidents.create(new IncidentService.Create("Race case", null, "HIGH", null,
                    List.of(alertId)), actor).incident().incidentId();
            final long caseId = id;
            CountDownLatch begin = new CountDownLatch(1);
            Future<String> one = pool.submit(() -> update(caseId, "INVESTIGATING", begin));
            Future<String> two = pool.submit(() -> update(caseId, "CONTAINED_MONITORED", begin));
            begin.countDown();
            List<String> results = List.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS));
            assertEquals(1, results.stream().filter("SAVED"::equals).count());
            assertEquals(1, results.stream().filter("CONFLICT"::equals).count());
            assertEquals(2, incidents.get(caseId).incident().rowVersion());

            CountDownLatch notesStart = new CountDownLatch(1);
            Future<?> note1 = pool.submit(() -> { await(notesStart); incidents.addNote(caseId,
                    new IncidentService.NewNote("First analyst's observation"), actor); });
            Future<?> note2 = pool.submit(() -> { await(notesStart); incidents.addNote(caseId,
                    new IncidentService.NewNote("Second analyst's observation"), actor); });
            notesStart.countDown();
            note1.get(20, TimeUnit.SECONDS);
            note2.get(20, TimeUnit.SECONDS);
            var detail = incidents.get(caseId);
            assertEquals(2, detail.notes().size());
            assertEquals(4, detail.incident().rowVersion());
        } finally {
            if (id != null) {
                jdbc.update("DELETE FROM incident_note WHERE incident_id=?", id);
                jdbc.update("DELETE FROM incident_alert WHERE incident_id=?", id);
                jdbc.update("DELETE FROM incident WHERE incident_id=?", id);
            }
            jdbc.update("DELETE FROM alert WHERE alert_id=?", alertId);
            jdbc.update("DELETE FROM app_user WHERE user_id=?", actor);
        }
    }

    @Test
    void failedLinkingRollsBackTheWholeNewCase() {
        String unique = UUID.randomUUID().toString().substring(0, 10);
        long actor = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?,'ANALYST') RETURNING user_id",
                Long.class, "rollback_" + unique);
        long validAlert = jdbc.queryForObject("""
                INSERT INTO alert(rule_id,severity,reason,entity_key,match_key)
                VALUES ('DET-01','HIGH','Test detection',?,?) RETURNING alert_id
                """, Long.class, "rollback_" + unique, "rollback_key_" + unique);
        String title = "Rollback check " + unique;
        try {
            var error = assertThrows(ResponseStatusException.class, () ->
                    incidents.create(new IncidentService.Create(title, null, "HIGH", null,
                            List.of(validAlert, Long.MAX_VALUE)), actor));
            assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incident WHERE title=?",
                    Integer.class, title));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM incident_alert WHERE alert_id=?",
                    Integer.class, validAlert));
        } finally {
            jdbc.update("DELETE FROM alert WHERE alert_id=?", validAlert);
            jdbc.update("DELETE FROM app_user WHERE user_id=?", actor);
        }
    }

    private String update(long id, String status, CountDownLatch start) {
        await(start);
        try {
            incidents.edit(id, new IncidentService.Edit(1, null, null, null,
                    status, null, null, null));
            return "SAVED";
        } catch (ResponseStatusException error) {
            if (error.getStatusCode() == HttpStatus.CONFLICT) return "CONFLICT";
            throw error;
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out awaiting thread");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
