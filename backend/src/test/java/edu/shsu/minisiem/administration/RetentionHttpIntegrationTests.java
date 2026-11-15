package edu.shsu.minisiem.administration;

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

/** Real browser-style sessions: role checks and CSRF still protect dangerous deletes. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RetentionHttpIntegrationTests {
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired JsonMapper json;

    @Test
    void retentionPreviewIsAdminOnlyAndPurgeNeedsCsrfAndConfirmation() throws Exception {
        String tag = UUID.randomUUID().toString().substring(0, 10);
        String adminName = "ret_http_admin_" + tag;
        String analystName = "ret_http_analyst_" + tag;
        long admin = user(adminName, "ADMIN");
        long analyst = user(analystName, "ANALYST");
        String previewPath = "/api/v1/admin/retention/preview?before=2020-01-01T00:00:00Z";
        String purgePath = "/api/v1/admin/retention/purge";
        try {
            assertEquals(401, get(client(), previewPath).statusCode());
            HttpClient analystClient = client();
            login(analystClient, analystName);
            assertEquals(403, get(analystClient, previewPath).statusCode());
            HttpClient adminClient = client();
            String token = login(adminClient, adminName);
            var preview = get(adminClient, previewPath);
            assertEquals(200, preview.statusCode(), preview.body());
            assertTrue(json.readTree(preview.body()).has("events"));
            assertEquals(403, post(adminClient, purgePath, "{}", null).statusCode());
            assertEquals(400, post(adminClient, purgePath, """
                    {"before":"2020-01-01T00:00:00Z", "expectedEvents":0,
                     "expectedAlerts":0,"expectedIncidents":0,"confirmation":"PURGE"}
                    """, token).statusCode());
        } finally {
            jdbc.update("DELETE FROM audit_entry WHERE actor_user_id IN (?,?)", admin, analyst);
            jdbc.update("DELETE FROM user_credential WHERE user_id IN (?,?)", admin, analyst);
            jdbc.update("DELETE FROM app_user WHERE user_id IN (?,?)", admin, analyst);
        }
    }

    private long user(String username, String role) {
        long id = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?,?) RETURNING user_id",
                Long.class, username, role);
        jdbc.update("INSERT INTO user_credential(user_id,password_hash) VALUES (?,?)",
                id, passwords.encode("temporary-maintenance-test-password"));
        return id;
    }

    private String login(HttpClient client, String username) throws Exception {
        String token = json.readTree(get(client, "/api/v1/session/csrf").body()).path("token").asText();
        var response = post(client, "/api/v1/session/login",
                json.writeValueAsString(Map.of("username", username,
                        "password", "temporary-maintenance-test-password")), token);
        assertEquals(200, response.statusCode(), response.body());
        // The CSRF cookie changes at login. Grab the fresh token, dont reuse the old one.
        return json.readTree(get(client, "/api/v1/session/csrf").body()).path("token").asText();
    }

    private HttpClient client() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(HttpClient client, String path, String body, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json");
        if (token != null) request.header("X-XSRF-TOKEN", token);
        return client.send(request.POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
