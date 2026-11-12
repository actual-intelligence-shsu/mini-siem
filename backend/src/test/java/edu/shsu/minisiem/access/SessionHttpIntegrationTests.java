package edu.shsu.minisiem.access;

import static org.junit.jupiter.api.Assertions.*;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/** Exercises real HTTP sessions, CSRF, roles, and ingestion against local PostgreSQL. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SessionHttpIntegrationTests {
    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private JsonMapper json;

    @Test
    void administratorCanLogInUploadAndLogOut() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String username = "http_admin_" + suffix;
        long userId = createUser(username, "ADMIN");
        long sourceId = jdbc.queryForObject(
                "INSERT INTO source(name, category) VALUES (?, 'IAM') RETURNING source_id",
                Long.class, "http_iam_" + suffix);
        try {
            HttpClient client = newClient();
            assertEquals(401, get(client, "/api/v1/session/me").statusCode());
            String token = csrf(client);
            assertEquals(200, login(client, username, "local-test-password", token).statusCode());
            assertTrue(get(client, "/api/v1/session/me").body().contains(username));

            // Login creates a fresh CSRF token; get it again before the next POST.
            token = csrf(client);
            String event = "{\"timestamp\":\"2026-11-10T16:00:00Z\",\"event_type\":\"login\","
                    + "\"outcome\":\"success\",\"account_key\":\"" + username + "\"}\n";
            HttpResponse<String> upload = upload(client, sourceId, event, token);
            assertEquals(200, upload.statusCode(), upload.body());
            assertTrue(upload.body().contains("\"accepted\":1"), upload.body());

            HttpResponse<String> auditList = get(client, "/api/v1/admin/audit?actor=" + username);
            assertEquals(200, auditList.statusCode(), auditList.body());
            assertTrue(auditList.body().contains("IMPORT_EVENTS"), auditList.body());

            token = csrf(client);
            HttpResponse<String> logout = postJson(client, "/api/v1/session/logout", "{}", token);
            assertEquals(204, logout.statusCode(), logout.body());
            assertEquals(401, get(client, "/api/v1/session/me").statusCode());
            assertEquals(3, jdbc.queryForObject(
                    "SELECT count(*) FROM audit_entry WHERE actor_user_id=? AND action IN ('LOGIN','IMPORT_EVENTS','LOGOUT')",
                    Integer.class, userId).intValue());
        } finally {
            // The HTTP server uses separate transactions, so remove this test's records.
            jdbc.update("DELETE FROM rejected_record WHERE batch_id IN (SELECT batch_id FROM import_batch WHERE source_id=?)", sourceId);
            jdbc.update("DELETE FROM event WHERE source_id=?", sourceId);
            jdbc.update("DELETE FROM import_batch WHERE source_id=?", sourceId);
            jdbc.update("DELETE FROM source WHERE source_id=?", sourceId);
            deleteUser(userId);
        }
    }

    @Test
    void analystCanLogInButCannotUploadAsAdmin() throws Exception {
        String username = "http_analyst_" + UUID.randomUUID().toString().substring(0, 8);
        long userId = createUser(username, "ANALYST");
        try {
            HttpClient client = newClient();
            String token = csrf(client);
            assertEquals(200, login(client, username, "local-test-password", token).statusCode());
            assertTrue(get(client, "/api/v1/session/me").body().contains("ANALYST"));
            assertEquals(403, get(client, "/api/v1/admin/audit").statusCode());
            token = csrf(client);
            HttpResponse<String> denied = upload(client, 1, "{}\n", token);
            assertEquals(403, denied.statusCode(), denied.body());
        } finally {
            deleteUser(userId);
        }
    }


    @Test
    void failedLoginIsAuditedWithoutAUserId() throws Exception {
        String username = "invalid_login_" + UUID.randomUUID().toString().substring(0, 8);
        try {
            HttpClient client = newClient();
            String token = csrf(client);
            assertEquals(401, login(client, username, "wrong-password", token).statusCode());
            assertEquals(1, jdbc.queryForObject(
                    "SELECT count(*) FROM audit_entry WHERE actor_name_at_time=? AND actor_user_id IS NULL AND action='LOGIN' AND outcome='FAILURE'",
                    Integer.class, username).intValue());
        } finally {
            jdbc.update("DELETE FROM audit_entry WHERE actor_name_at_time=?", username);
        }
    }

    private long createUser(String username, String role) {
        long id = jdbc.queryForObject(
                "INSERT INTO app_user(username, role) VALUES (?, ?) RETURNING user_id",
                Long.class, username, role);
        jdbc.update("INSERT INTO user_credential(user_id, password_hash) VALUES (?, ?)",
                id, encoder.encode("local-test-password"));
        return id;
    }

    private void deleteUser(long id) {
        jdbc.update("DELETE FROM audit_entry WHERE actor_user_id=?", id);
        jdbc.update("DELETE FROM user_credential WHERE user_id=?", id);
        jdbc.update("DELETE FROM app_user WHERE user_id=?", id);
    }

    private HttpClient newClient() {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        return HttpClient.newBuilder().cookieHandler(cookies).build();
    }

    private String csrf(HttpClient client) throws Exception {
        HttpResponse<String> result = get(client, "/api/v1/session/csrf");
        assertEquals(200, result.statusCode(), result.body());
        return json.readTree(result.body()).path("token").asText();
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> login(HttpClient client, String username, String password, String csrf) throws Exception {
        String body = json.writeValueAsString(java.util.Map.of("username", username, "password", password));
        return postJson(client, "/api/v1/session/login", body, csrf);
    }

    private HttpResponse<String> postJson(HttpClient client, String path, String body, String csrf) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> upload(HttpClient client, long sourceId, String event, String csrf) throws Exception {
        String boundary = "MiniSiemTestBoundary";
        String body = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"sourceId\"\r\n\r\n" + sourceId + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"test.jsonl\"\r\n"
                + "Content-Type: application/x-ndjson\r\n\r\n" + event + "\r\n"
                + "--" + boundary + "--\r\n";
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/admin/ingest"))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("X-XSRF-TOKEN", csrf)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
