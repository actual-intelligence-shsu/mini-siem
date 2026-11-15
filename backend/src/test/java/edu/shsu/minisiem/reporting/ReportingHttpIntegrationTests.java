package edu.shsu.minisiem.reporting;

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

/** Real HTTP session security for dashboard JSON and downloadable CSV. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReportingHttpIntegrationTests {
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder passwords;
    @Autowired JsonMapper json;

    @Test
    void loggedInAnalystCanReadDashboardAndDownloadReports() throws Exception {
        String username = "report_http_" + UUID.randomUUID().toString().substring(0, 9);
        long user = jdbc.queryForObject("""
                INSERT INTO app_user(username,role) VALUES (?,'ANALYST') RETURNING user_id
                """, Long.class, username);
        jdbc.update("INSERT INTO user_credential(user_id,password_hash) VALUES (?,?)",
                user, passwords.encode("local-reporting-test-password"));
        try {
            assertEquals(401, get(client(), "/api/v1/dashboard").statusCode());
            assertEquals(401, get(client(), "/api/v1/reports/export").statusCode());
            HttpClient analyst = client();
            String token = json.readTree(get(analyst, "/api/v1/session/csrf").body()).path("token").asText();
            var login = analyst.send(HttpRequest.newBuilder(url("/api/v1/session/login"))
                    .header("Content-Type", "application/json")
                    .header("X-XSRF-TOKEN", token)
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of(
                            "username", username, "password", "local-reporting-test-password"))))
                    .build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, login.statusCode(), login.body());

            var dashboard = get(analyst, "/api/v1/dashboard?period=7d");
            assertEquals(200, dashboard.statusCode(), dashboard.body());
            assertEquals("7d", json.readTree(dashboard.body()).path("period").asText());
            assertTrue(json.readTree(dashboard.body()).path("trend").size() >= 7);
            assertTrue(json.readTree(dashboard.body()).has("lastRefreshedAt"));
            assertTrue(json.readTree(dashboard.body()).has("openAlertsBySeverity"));
            assertEquals(200, get(analyst, "/api/v1/reports/summary?period=1h").statusCode());

            var exported = get(analyst, "/api/v1/reports/export?type=summary&period=7d");
            assertEquals(200, exported.statusCode(), exported.body());
            assertTrue(exported.headers().firstValue("Content-Type").orElse("").contains("text/csv"));
            assertTrue(exported.headers().firstValue("Content-Disposition").orElse("")
                    .contains("attachment"));
            assertTrue(exported.body().startsWith("section,name,value"));
            assertEquals(400, get(analyst, "/api/v1/reports/export?type=nope").statusCode());
            assertEquals(400, get(analyst, "/api/v1/dashboard?period=2years").statusCode());
            assertEquals(400, get(analyst, "/api/v1/dashboard?from=2026-01-01T00:00:00Z").statusCode());
        } finally {
            jdbc.update("DELETE FROM audit_entry WHERE actor_user_id=?", user);
            jdbc.update("DELETE FROM user_credential WHERE user_id=?", user);
            jdbc.update("DELETE FROM app_user WHERE user_id=?", user);
        }
    }

    private HttpClient client() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    private URI url(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> get(HttpClient client, String path) throws Exception {
        return client.send(HttpRequest.newBuilder(url(path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
