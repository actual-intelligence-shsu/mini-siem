package edu.shsu.minisiem.investigation;

import static org.junit.jupiter.api.Assertions.*;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/** Two real login sessions, CSRF, incident workflow, and audit entries over HTTP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class IncidentHttpIntegrationTests {
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired JsonMapper json;

    @Test
    void twoAnalystsCanInvestigateAndStaleEditsAreRejected() throws Exception {
        String unique = UUID.randomUUID().toString().substring(0, 9);
        long firstUser = user("incident_http_a_" + unique);
        long secondUser = user("incident_http_b_" + unique);
        long firstAlert = alert("DET-01", "http_incident_a_" + unique);
        long secondAlert = alert("DET-05", "http_incident_b_" + unique);
        Long incidentId = null;
        try {
            assertEquals(401, get(client(), "/api/v1/incidents").statusCode());
            HttpClient first = client();
            HttpClient second = client();
            String csrfA = login(first, "incident_http_a_" + unique);
            String csrfB = login(second, "incident_http_b_" + unique);
            // A POST without the CSRF header must never create a case.
            assertEquals(403, change(first, "POST", "/api/v1/incidents", "{}", null).statusCode());
            var created = change(first, "POST", "/api/v1/incidents", """
                    {"title":"Check cross-source activity %s", "severity":"HIGH", "status":"INVESTIGATING",
                     "alertIds":[%d]}
                    """.formatted(unique, firstAlert), csrfA);
            assertEquals(201, created.statusCode(), created.body());
            var createdIncident = json.readTree(created.body()).path("incident");
            incidentId = createdIncident.path("incidentId").asLong();
            assertTrue(incidentId > 0);
            assertEquals("INVESTIGATING", createdIncident.path("status").asText());
            // Verify the search response and keyword length limit
            var search = get(second, "/api/v1/incidents?status=INVESTIGATING&size=1&q=ACTIVITY%20" + unique);
            assertEquals(200, search.statusCode(), search.body());
            var matches = json.readTree(search.body());
            assertEquals(1, matches.path("totalElements").asInt());
            assertEquals(incidentId.longValue(), matches.path("content").get(0).path("incidentId").asLong());
            assertEquals(200, get(second, "/api/v1/incidents?q=" + "x".repeat(100)).statusCode());
            assertEquals(400, get(second, "/api/v1/incidents?q=" + "x".repeat(101)).statusCode());
            assertEquals("INVESTIGATING", json.readTree(get(second, "/api/v1/incidents/" + incidentId).body())
                    .path("incident").path("status").asText());
            assertEquals(1, json.readTree(get(first, "/api/v1/alerts/" + firstAlert).body())
                    .path("incidents").size());
            var edited = change(first, "PATCH", "/api/v1/incidents/" + incidentId,
                    """
                    {"rowVersion":1,"description":"Reviewed additional evidence","ownerId":%d,"alertIds":[%d]}
                    """.formatted(secondUser, secondAlert), csrfA);
            assertEquals(200, edited.statusCode(), edited.body());
            var updated = json.readTree(get(second, "/api/v1/incidents/" + incidentId).body());
            assertEquals(2, updated.path("alerts").size());
            assertEquals(secondUser, updated.path("incident").path("ownerId").asLong());
            assertEquals("Reviewed additional evidence", updated.path("description").asText());
            var note = change(second, "POST", "/api/v1/incidents/" + incidentId + "/notes",
                    "{\"body\":\"Looking into another security source\"}", csrfB);
            assertEquals(201, note.statusCode(), note.body());
            assertEquals(3, json.readTree(note.body()).path("incident").path("rowVersion").asInt());
            assertEquals(secondUser, json.readTree(note.body()).path("notes").get(0)
                    .path("authorId").asLong());
            var stale = change(first, "PATCH", "/api/v1/incidents/" + incidentId,
                    "{\"rowVersion\":1,\"status\":\"CLOSED\",\"resolutionSummary\":\"Done\"}", csrfA);
            assertEquals(409, stale.statusCode(), stale.body());
            var missingReason = change(first, "PATCH", "/api/v1/incidents/" + incidentId,
                    "{\"rowVersion\":3,\"status\":\"CLOSED\"}", csrfA);
            assertEquals(400, missingReason.statusCode(), missingReason.body());
            var closed = change(first, "PATCH", "/api/v1/incidents/" + incidentId,
                    "{\"rowVersion\":3,\"status\":\"CLOSED\",\"resolutionSummary\":\"Confirmed and contained\"}", csrfA);
            assertEquals(200, closed.statusCode(), closed.body());
            assertEquals("CLOSED", json.readTree(closed.body()).path("incident").path("status").asText());
            assertTrue(json.readTree(get(first, "/api/v1/incidents?status=CLOSED").body())
                    .path("content").size() >= 1);
            assertTrue(jdbc.queryForObject("SELECT count(*) FROM audit_entry WHERE target_type='INCIDENT' AND target_id=?",
                    Integer.class, Long.toString(incidentId)) >= 4);
            assertEquals(400, get(first, "/api/v1/incidents?size=999").statusCode());
        } finally {
            if (incidentId != null) {
                jdbc.update("DELETE FROM incident_note WHERE incident_id=?", incidentId);
                jdbc.update("DELETE FROM incident_alert WHERE incident_id=?", incidentId);
                jdbc.update("DELETE FROM incident WHERE incident_id=?", incidentId);
                jdbc.update("DELETE FROM audit_entry WHERE target_type='INCIDENT' AND target_id=?",
                        Long.toString(incidentId));
            }
            jdbc.update("DELETE FROM alert WHERE alert_id IN (?,?)", firstAlert, secondAlert);
            jdbc.update("DELETE FROM audit_entry WHERE actor_user_id IN (?,?)", firstUser, secondUser);
            jdbc.update("DELETE FROM user_credential WHERE user_id IN (?,?)", firstUser, secondUser);
            jdbc.update("DELETE FROM app_user WHERE user_id IN (?,?)", firstUser, secondUser);
        }
    }

    private long user(String username) {
        long id = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?,'ANALYST') RETURNING user_id",
                Long.class, username);
        jdbc.update("INSERT INTO user_credential(user_id,password_hash) VALUES (?,?)",
                id, passwords.encode("temporary-case-test-password"));
        return id;
    }

    private long alert(String rule, String key) {
        return jdbc.queryForObject("""
                INSERT INTO alert(rule_id,severity,reason,entity_key,match_key)
                VALUES (?,'HIGH','Needs attention',?,?) RETURNING alert_id
                """, Long.class, rule, key, key);
    }

    private String login(HttpClient client, String username) throws Exception {
        String token = json.readTree(get(client, "/api/v1/session/csrf").body()).path("token").asText();
        var response = change(client, "POST", "/api/v1/session/login",
                json.writeValueAsString(Map.of("username", username,
                        "password", "temporary-case-test-password")), token);
        assertEquals(200, response.statusCode(), response.body());
        // Login refreshes the CSRF cookie, so the old token is no longer valid.
        return json.readTree(get(client, "/api/v1/session/csrf").body()).path("token").asText();
    }

    private HttpClient client() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> change(HttpClient client, String method, String path,
                                        String body, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json");
        if (token != null) request.header("X-XSRF-TOKEN", token);
        return client.send(request.method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
