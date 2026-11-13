package edu.shsu.minisiem.administration;

import static org.junit.jupiter.api.Assertions.*;

import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;

/** Real HTTP check: auth, CSRF, CRUD, import, audit, and no password leakage. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminHttpIntegrationTests {
    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @Autowired JsonMapper json;

    @Test
    void administratorCanManageDemoDataAndAnalystCannot() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String admin = "setup_admin_" + suffix;
        String analyst = "setup_analyst_" + suffix;
        String managed = "setup_new_" + suffix;
        String sourceName = "setup_source_" + suffix;
        String accountKey = "setup_account_" + suffix;
        long adminId = createUser(admin, "ADMIN");
        long analystId = createUser(analyst, "ANALYST");
        try {
            HttpClient anonymous = client();
            assertEquals(401, request(anonymous, "GET", "/api/v1/admin/users", null, null).statusCode());
            HttpClient nonAdmin = client();
            assertEquals(200, login(nonAdmin, analyst).statusCode());
            assertEquals(403, request(nonAdmin, "GET", "/api/v1/admin/sources", null, null).statusCode());

            HttpClient owner = client();
            assertEquals(200, login(owner, admin).statusCode());
            String token = csrf(owner); // login regenerates the CSRF token
            String newUser = json.writeValueAsString(java.util.Map.of(
                    "username", managed, "role", "ANALYST", "password", "another-test-password"));
            HttpResponse<String> user = request(owner, "POST", "/api/v1/admin/users", newUser, token);
            assertEquals(201, user.statusCode(), user.body());
            assertFalse(user.body().contains("password"));
            assertEquals(1, json.readTree(user.body()).path("rowVersion").asInt());
            long managedId = json.readTree(user.body()).path("userId").asLong();

            String newSource = json.writeValueAsString(java.util.Map.of(
                    "name", sourceName, "category", "IAM", "enabled", true));
            HttpResponse<String> source = request(owner, "POST", "/api/v1/admin/sources", newSource, token);
            assertEquals(201, source.statusCode(), source.body());
            assertEquals("IAM", json.readTree(source.body()).path("category").asText());

            String body = "--boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"accounts.csv\"\r\n"
                    + "Content-Type: text/csv\r\n\r\n"
                    + "account_key,status,department,privileged,effective_at\n"
                    + accountKey + ",TERMINATED,IT,FALSE,2026-01-01T00:00:00Z\n"
                    + "\r\n--boundary--\r\n";
            HttpResponse<String> upload = owner.send(HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/api/v1/admin/context/import"))
                    .header("Content-Type", "multipart/form-data; boundary=boundary")
                    .header("X-XSRF-TOKEN", token)
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, upload.statusCode(), upload.body());
            assertEquals(1, json.readTree(upload.body()).path("added").asInt());
            assertEquals(200, request(owner, "GET", "/api/v1/admin/context", null, null).statusCode());
            String audit = request(owner, "GET", "/api/v1/admin/audit?actor=" + admin,
                    null, null).body();
            assertTrue(audit.contains("IMPORT_ACCOUNT_CONTEXT"));
            assertTrue(audit.contains("CREATE_USER"));
            assertTrue(audit.contains("CREATE_SOURCE"));
        } finally {
            Long accountId = jdbc.query("SELECT account_id FROM account WHERE account_key=?",
                    (rs, row) -> rs.getLong(1), accountKey).stream().findFirst().orElse(null);
            if (accountId != null) {
                jdbc.update("DELETE FROM account_context_revision WHERE account_id=?", accountId);
                jdbc.update("DELETE FROM account WHERE account_id=?", accountId);
            }
            jdbc.update("DELETE FROM source WHERE name=?", sourceName);
            Long managedId = jdbc.query("SELECT user_id FROM app_user WHERE username=?",
                    (rs, row) -> rs.getLong(1), managed).stream().findFirst().orElse(null);
            if (managedId != null) {
                jdbc.update("DELETE FROM user_credential WHERE user_id=?", managedId);
                jdbc.update("DELETE FROM app_user WHERE user_id=?", managedId);
            }
            removeUser(adminId);
            removeUser(analystId);
        }
    }

    private long createUser(String name, String role) {
        long id = jdbc.queryForObject("INSERT INTO app_user(username,role) VALUES (?,?) RETURNING user_id",
                Long.class, name, role);
        jdbc.update("INSERT INTO user_credential(user_id,password_hash) VALUES (?,?)",
                id, encoder.encode("local-admin-test-password"));
        return id;
    }

    private void removeUser(long id) {
        jdbc.update("DELETE FROM audit_entry WHERE actor_user_id=?", id);
        jdbc.update("DELETE FROM user_credential WHERE user_id=?", id);
        jdbc.update("DELETE FROM app_user WHERE user_id=?", id);
    }

    private HttpClient client() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL)).build();
    }

    private String csrf(HttpClient client) throws Exception {
        var result = request(client, "GET", "/api/v1/session/csrf", null, null);
        assertEquals(200, result.statusCode(), result.body());
        return json.readTree(result.body()).path("token").asText();
    }

    private HttpResponse<String> login(HttpClient client, String user) throws Exception {
        return request(client, "POST", "/api/v1/session/login",
                json.writeValueAsString(java.util.Map.of("username", user,
                        "password", "local-admin-test-password")), csrf(client));
    }

    private HttpResponse<String> request(HttpClient client, String method, String path,
                                         String body, String csrf) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (body != null) request.header("Content-Type", "application/json");
        if (csrf != null) request.header("X-XSRF-TOKEN", csrf);
        request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
