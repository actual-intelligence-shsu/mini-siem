package edu.shsu.minisiem.investigation;

import static org.junit.jupiter.api.Assertions.*;

import edu.shsu.minisiem.detection.AlertController;
import edu.shsu.minisiem.administration.service.AuditService;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** Real PostgreSQL checks: creation, relationships, notes and conflict protection. */
@SpringBootTest
@Transactional
class IncidentIntegrationTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired IncidentService incidents;
    @Autowired JsonMapper json;
    @Autowired AuditService audit;

    private long actor, secondAnalyst, firstAlert, secondAlert, firstEvent, secondEvent;

    @BeforeEach
    void seed() {
        String unique = UUID.randomUUID().toString().substring(0, 10);
        actor = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?,'ANALYST') RETURNING user_id",
                Long.class, "case_" + unique);
        secondAnalyst = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?,'ANALYST') RETURNING user_id",
                Long.class, "case_2_" + unique);
        firstAlert = alert("DET-01", unique);
        secondAlert = alert("DET-05", unique);
        firstEvent = event("IAM", unique, actor);
        secondEvent = event("FIREWALL", unique, actor);
        jdbc.update("INSERT INTO alert_event(alert_id,event_id) VALUES (?,?)", firstAlert, firstEvent);
        jdbc.update("INSERT INTO alert_event(alert_id,event_id) VALUES (?,?)", secondAlert, secondEvent);
    }

    @Test
    void createsAnIncidentWithMultipleRuleAlertsAndShowsReverseLinks() {
        var created = incidents.create(new IncidentService.Create("Suspected compromise",
                "Two different suspicious signals", "HIGH", actor, List.of(secondAlert, firstAlert)), actor);
        assertEquals("OPEN", created.incident().status());
        assertEquals(1, created.incident().rowVersion());
        assertEquals(Long.valueOf(actor), created.incident().ownerId());
        assertEquals(2, created.alerts().size());
        assertEquals(firstAlert, created.alerts().get(0).alertId());
        assertEquals(secondAlert, created.alerts().get(1).alertId());
        assertEquals(2, created.incident().alertCount());
        assertEquals("DET-01", created.alerts().get(0).ruleId());
        assertEquals("DET-05", created.alerts().get(1).ruleId());
        assertEquals(List.of(firstEvent), created.alerts().get(0).eventIds());
        assertEquals(List.of(secondEvent), created.alerts().get(1).eventIds());
        var fromAlert = new AlertController(jdbc, audit, json).detail(firstAlert);
        assertEquals(created.incident().incidentId(), fromAlert.incidents().getFirst().incidentId());
        assertEquals("OPEN", fromAlert.incidents().getFirst().status());
    }

    @Test
    void createsClosedIncidentWithResolutionAssigneeAndInitialNotes() {
        var created = incidents.create(new IncidentService.Create("Investigated login", "Reviewed account activity",
                "MEDIUM", secondAnalyst, List.of(firstAlert), "CLOSED", "Confirmed authorized activity",
                List.of("Reviewed login evidence", "Confirmed with the account owner")), actor);

        var stored = incidents.get(created.incident().incidentId());
        assertEquals("CLOSED", stored.incident().status());
        assertEquals("Confirmed authorized activity", stored.resolutionSummary());
        assertEquals(Long.valueOf(secondAnalyst), stored.incident().ownerId());
        assertEquals(List.of(firstAlert), stored.alerts().stream().map(IncidentService.AlertLink::alertId).toList());
        assertEquals(List.of("Reviewed login evidence", "Confirmed with the account owner"),
                stored.notes().stream().map(IncidentService.Note::body).toList());
        assertTrue(stored.notes().stream().allMatch(note -> note.authorId() == actor));
    }

    @Test
    void canAssignUnassignAndFilterIncidents() {
        var a = incidents.create(new IncidentService.Create("Case A", null, "LOW", null,
                List.of(firstAlert)), actor);
        var b = incidents.create(new IncidentService.Create("Case B", null, "CRITICAL", actor,
                List.of(secondAlert)), actor);
        assertNull(a.incident().ownerId());
        assertEquals(1, incidents.list(0, 25, "OPEN", "LOW", null).content().stream()
                .filter(s -> s.incidentId() == a.incident().incidentId()).count());
        assertEquals(b.incident().incidentId(), incidents.list(0, 5, "OPEN", "CRITICAL", actor)
                .content().getFirst().incidentId());
        var assigned = incidents.edit(a.incident().incidentId(),
                new IncidentService.Edit(1, null, null, null, null, secondAnalyst, null, null));
        assertEquals(Long.valueOf(secondAnalyst), assigned.incident().ownerId());
        // A user can be disabled after assignment; that shouldn't freeze the case.
        jdbc.update("UPDATE app_user SET active=false WHERE user_id=?", secondAnalyst);
        var progressing = incidents.edit(a.incident().incidentId(),
                new IncidentService.Edit(2, null, null, null, "INVESTIGATING", null, null, null));
        assertEquals("INVESTIGATING", progressing.incident().status());
        var unassigned = incidents.edit(a.incident().incidentId(),
                new IncidentService.Edit(3, null, null, null, null, null, true, null));
        assertNull(unassigned.incident().ownerId());
        assertEquals(4, unassigned.incident().rowVersion());
        bad(() -> incidents.edit(a.incident().incidentId(),
                new IncidentService.Edit(4, null, null, null, null, secondAnalyst, null, null)));
    }

    // Verify that search filters both the page and the total count
    @Test
    void searchesIncidentsBeforePaginationAndCountsOnlyMatches() {
        String prefix = UUID.randomUUID().toString();
        String search = prefix + "_%!";
        var first = incidents.create(new IncidentService.Create(search + " first", null, "LOW", actor,
                List.of(firstAlert)), actor).incident();
        var second = incidents.create(new IncidentService.Create(search + " second", null, "HIGH", null,
                List.of(secondAlert)), actor).incident();
        incidents.create(new IncidentService.Create(prefix + "AB! unrelated", null, "HIGH", null,
                List.of(secondAlert)), actor);

        var newest = incidents.list(0, 1, null, null, null, search.toUpperCase(Locale.ROOT));
        var older = incidents.list(1, 1, null, null, null, search);
        assertEquals(2, newest.totalElements());
        assertEquals(2, older.totalElements());
        assertEquals(second.incidentId(), newest.content().getFirst().incidentId());
        assertEquals(first.incidentId(), older.content().getFirst().incidentId());
        assertEquals(1, incidents.list(0, 1, "OPEN", "LOW", null, search).totalElements());
        assertEquals(first.incidentId(), incidents.list(0, 1, null, null, null, first.ownerUsername())
                .content().getFirst().incidentId());
        assertEquals(first.incidentId(), incidents.list(0, 1, null, null, actor,
                "inc-%03d".formatted(first.incidentId())).content().getFirst().incidentId());
    }

    @Test
    void closeRequiresSummaryAndStaleChangesNeverOverwriteSavedWork() {
        long id = create();
        bad(() -> incidents.edit(id, new IncidentService.Edit(1, null, null, null, "CLOSED",
                null, null, null)));
        var investigating = incidents.edit(id, new IncidentService.Edit(1, null, null,
                "CRITICAL", "INVESTIGATING", null, null, null));
        assertEquals(2, investigating.incident().rowVersion());
        assertEquals("INVESTIGATING", investigating.incident().status());
        conflict(() -> incidents.edit(id, new IncidentService.Edit(1, "Oops old edit", null,
                null, null, null, null, null)));
        var closed = incidents.edit(id, new IncidentService.Edit(2, null, null, null,
                "CLOSED", null, null, "Investigated and contained."));
        assertEquals("CLOSED", closed.incident().status());
        assertEquals("Investigated and contained.", closed.resolutionSummary());
        var reopened = incidents.edit(id, new IncidentService.Edit(3, null, null, null,
                "OPEN", null, null, null));
        assertNull(reopened.resolutionSummary()); // old conclusion does not apply after reopening
        assertEquals("OPEN", reopened.incident().status());
    }

    @Test
    void linkingAlertsUsesVersionsAndSkipsDuplicates() {
        long id = create();
        var linked = incidents.linkAlerts(id, new IncidentService.LinkAlerts(1,
                List.of(secondAlert, firstAlert, secondAlert)));
        assertEquals(2, linked.alerts().size());
        assertEquals(2, linked.incident().rowVersion());
        var replayed = incidents.linkAlerts(id, new IncidentService.LinkAlerts(2, List.of(secondAlert)));
        assertEquals(2, replayed.incident().rowVersion()); // no change, no bump
        conflict(() -> incidents.linkAlerts(id, new IncidentService.LinkAlerts(1, List.of(secondAlert))));
        assertEquals(2, incidents.get(id).alerts().size());
    }

    @Test
    void notesAreAppendedWithAuthorsAndInvalidateOldEdits() {
        long id = create();
        var once = incidents.addNote(id, new IncidentService.NewNote("Checked account sign-ins"), actor);
        var twice = incidents.addNote(id, new IncidentService.NewNote("Contacted account owner"), secondAnalyst);
        assertEquals(2, twice.notes().size());
        assertEquals(actor, twice.notes().get(0).authorId());
        assertEquals(secondAnalyst, twice.notes().get(1).authorId());
        assertTrue(twice.notes().get(0).noteId() < twice.notes().get(1).noteId());
        assertEquals("Checked account sign-ins", twice.notes().get(0).body());
        assertEquals("Contacted account owner", twice.notes().get(1).body());
        assertEquals(3, twice.incident().rowVersion());
        assertEquals(1, once.notes().size());
        conflict(() -> incidents.edit(id, new IncidentService.Edit(1, "Stale title",
                null, null, null, null, null, null)));
        bad(() -> incidents.addNote(id, new IncidentService.NewNote("   "), actor));
        assertEquals(2, incidents.get(id).notes().size());
    }

    @Test
    void rejectsInvalidInputBeforeSavingAnything() {
        int before = jdbc.queryForObject("SELECT count(*) FROM incident", Integer.class);
        bad(() -> incidents.create(new IncidentService.Create(" ", null, "LOW", null,
                List.of(firstAlert)), actor));
        bad(() -> incidents.create(new IncidentService.Create("Bad", null, "SUPER", null,
                List.of(firstAlert)), actor));
        bad(() -> incidents.create(new IncidentService.Create("Bad", null, "LOW", -1L,
                List.of(firstAlert)), actor));
        bad(() -> incidents.create(new IncidentService.Create("Bad", null, "LOW", null,
                List.of()), actor));
        assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM incident", Integer.class));
    }

    @Test
    void pagingAndFilterValidation() {
        long id = create();
        assertEquals(id, incidents.list(0, 1, "OPEN", "HIGH", actor).content().getFirst().incidentId());
        assertEquals(0, incidents.list(1, 1, "OPEN", "HIGH", actor).content().size());
        assertEquals(1, incidents.list(0, 1, "OPEN", "HIGH", actor).totalElements());
        bad(() -> incidents.list(-1, 10, null, null, null));
        bad(() -> incidents.list(0, 101, null, null, null));
        bad(() -> incidents.list(0, 10, "INVALID", null, null));
        bad(() -> incidents.list(0, 10, null, "UNKNOWN", null));
        missing(() -> incidents.get(Long.MAX_VALUE));
    }

    private long create() {
        return incidents.create(new IncidentService.Create("Investigate login", "User activity",
                "HIGH", actor, List.of(firstAlert)), actor).incident().incidentId();
    }

    private long alert(String rule, String unique) {
        return jdbc.queryForObject("""
                INSERT INTO alert(rule_id,severity,reason,entity_key,match_key)
                VALUES (?,'HIGH','Possible suspicious behavior',?,?) RETURNING alert_id
                """, Long.class, rule, "case_" + unique, rule + "_incident_" + unique);
    }

    private long event(String category, String unique, long uploader) {
        long source = jdbc.queryForObject("INSERT INTO source(name,category) VALUES (?,?) RETURNING source_id",
                Long.class, "case_source_" + category + unique, category);
        long batch = jdbc.queryForObject("""
                INSERT INTO import_batch(source_id,uploaded_by,status) VALUES (?,?,'COMPLETED') RETURNING batch_id
                """, Long.class, source, uploader);
        String fingerprint = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        return jdbc.queryForObject("""
                INSERT INTO event(batch_id,source_id,time_quality,category,event_type,outcome,raw_json,fingerprint)
                VALUES (?,?,'UNKNOWN',?,'test','failed','{}'::jsonb,?) RETURNING event_id
                """, Long.class, batch, source, category, fingerprint);
    }

    private void bad(org.junit.jupiter.api.function.Executable action) {
        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(ResponseStatusException.class, action).getStatusCode());
    }
    private void conflict(org.junit.jupiter.api.function.Executable action) {
        assertEquals(HttpStatus.CONFLICT,
                assertThrows(ResponseStatusException.class, action).getStatusCode());
    }
    private void missing(org.junit.jupiter.api.function.Executable action) {
        assertEquals(HttpStatus.NOT_FOUND,
                assertThrows(ResponseStatusException.class, action).getStatusCode());
    }
}
