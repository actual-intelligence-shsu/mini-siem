package edu.shsu.minisiem.investigation;

import static org.junit.jupiter.api.Assertions.*;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/** Check the actual HTTP session, role protection and JSON event response. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class EventHttpIntegrationTests {
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired JsonMapper json;

    @Test
    void analystCanSearchAndReadDetailsButAnonymousCannot() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String username = "event_reader_" + suffix;
        String sourceName = "event_http_" + suffix;
        long actorId = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?, 'ANALYST') RETURNING user_id",
                Long.class, username);
        jdbc.update("INSERT INTO user_credential(user_id,password_hash) VALUES (?,?)",
                actorId, passwords.encode("local-analyst-test-password"));
        long sourceId = jdbc.queryForObject("INSERT INTO source(name,category) VALUES (?, 'IAM') RETURNING source_id",
                Long.class, sourceName);
        long batchId = jdbc.queryForObject("""
                INSERT INTO import_batch(source_id,uploaded_by,status) VALUES (?,?,'COMPLETED') RETURNING batch_id
                """, Long.class, sourceId, actorId);
        String fingerprint = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        long eventId = jdbc.queryForObject("""
                INSERT INTO event(batch_id,source_id,account_key,occurred_at,time_quality,
                                  category,event_type,outcome,src_ip,raw_json,fingerprint)
                VALUES (?, ?, ?, ?, 'ORIGINAL', 'IAM', 'login', 'failed', '192.0.2.10', CAST(? AS jsonb), ?)
                RETURNING event_id
                """, Long.class, batchId, sourceId, username,
                Timestamp.from(Instant.parse("2026-11-10T12:00:00Z")),
                "{\"message\":\"test login\"}", fingerprint);
        try {
            HttpClient visitor = client();
            assertEquals(401, get(visitor, "/api/v1/events").statusCode());
            assertEquals(401, get(visitor, "/api/v1/events/filter-options").statusCode());
            assertEquals(401, get(visitor, "/api/v1/events/" + eventId).statusCode());

            HttpClient analyst = client();
            String token = json.readTree(get(analyst, "/api/v1/session/csrf").body())
                    .path("token").asText();
            HttpResponse<String> login = post(analyst, "/api/v1/session/login",
                    json.writeValueAsString(Map.of("username", username,
                            "password", "local-analyst-test-password")), token);
            assertEquals(200, login.statusCode(), login.body());
            // Verify an analyst can retrieve event filter values
            var options = get(analyst, "/api/v1/events/filter-options");
            assertEquals(200, options.statusCode(), options.body());
            var filters = json.readTree(options.body());
            assertTrue(filters.path("categories").toString().contains("\"IAM\""));
            assertTrue(filters.path("outcomes").toString().contains("\"failed\""));
            assertTrue(filters.path("eventTypes").toString().contains("\"login\""));

            String listPath = "/api/v1/events?accountKey=" + username
                    + "&category=IAM&outcome=failed&eventType=login&q=192.0.2&size=5";
            HttpResponse<String> list = get(analyst, listPath);
            assertEquals(200, list.statusCode(), list.body());
            assertEquals(1, json.readTree(list.body()).path("totalElements").asInt());
            assertEquals(eventId, json.readTree(list.body()).path("content").get(0).path("eventId").asLong());

            HttpResponse<String> detail = get(analyst, "/api/v1/events/" + eventId);
            assertEquals(200, detail.statusCode(), detail.body());
            assertEquals(sourceName, json.readTree(detail.body()).path("event").path("sourceName").asText());
            assertTrue(json.readTree(detail.body()).path("rawJson").asText().contains("test login"));
            assertEquals(400, get(analyst, "/api/v1/events?size=999").statusCode());
            assertEquals(404, get(analyst, "/api/v1/events/9223372036854775807").statusCode());
            assertEquals(403, get(analyst, "/api/v1/admin/users").statusCode());
        } finally {
            jdbc.update("DELETE FROM event WHERE event_id=?", eventId);
            jdbc.update("DELETE FROM import_batch WHERE batch_id=?", batchId);
            jdbc.update("DELETE FROM source WHERE source_id=?", sourceId);
            jdbc.update("DELETE FROM audit_entry WHERE actor_user_id=?", actorId);
            jdbc.update("DELETE FROM user_credential WHERE user_id=?", actorId);
            jdbc.update("DELETE FROM app_user WHERE user_id=?", actorId);
        }
    }

    private HttpClient client() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(HttpClient client, String path, String body,
                                      String token) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", token)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
