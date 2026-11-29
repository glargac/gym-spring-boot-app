package com.wellness.explain;

import static com.wellness.support.TestHttp.field;
import static org.assertj.core.api.Assertions.assertThat;

import com.wellness.support.TestHttp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** Over real HTTP with the application's REAL wiring: no API key is configured in tests, so the template path runs. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:explaintest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "app.admin.initial-password=admin-test-pass",
        "app.jwt.secret=test-secret-test-secret-test-secret-123456"})
class ExplanationHttpTest {

    @LocalServerPort int port;
    TestHttp http;
    String[] user;
    String token;
    String base;

    @BeforeEach
    void setUp() throws Exception {
        http = new TestHttp(port);
        user = http.register();
        token = http.login(user[1], "s3cret-pass");
        base = "/api/users/" + user[0];
        http.call("PUT", base + "/preferences", token, """
                {"goalCode":"LOSE_WEIGHT","locationCode":"GYM","dietTypeCode":"STANDARD","daysPerWeek":3,"hoursPerDay":1.5}""");
    }

    @Test
    void theAIConsentIsSeparateAndIsRequired() throws Exception {
        assertThat(field(http.call("GET", base + "/ai-consent", token, null).body(), "granted")).isEqualTo("false");

        var refused = http.call("POST", base + "/recommendation/explanation", token, null);
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(refused.body()).contains("permission to use an AI provider");

        // permission for health DOCUMENTS does not unlock AI
        http.call("PUT", base + "/health-consent", token, null);
        assertThat(http.call("POST", base + "/recommendation/explanation", token, null).statusCode()).isEqualTo(409);
    }

    @Test
    void withPermissionAndNoConfiguredModelTheUserGetsTheTemplateSummary() throws Exception {
        assertThat(http.call("PUT", base + "/ai-consent", token, null).statusCode()).isEqualTo(200);

        var r = http.call("POST", base + "/recommendation/explanation", token, null);

        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(field(r.body(), "source")).isEqualTo("TEMPLATE");
        assertThat(r.body()).contains("No AI service is configured", "not medical advice", "Full body + cardio");
    }

    @Test
    void withdrawingTheAIPermissionClosesTheDoorAgain() throws Exception {
        http.call("PUT", base + "/ai-consent", token, null);
        assertThat(http.call("POST", base + "/recommendation/explanation", token, null).statusCode()).isEqualTo(200);

        assertThat(field(http.call("DELETE", base + "/ai-consent", token, null).body(), "granted")).isEqualTo("false");
        assertThat(http.call("POST", base + "/recommendation/explanation", token, null).statusCode()).isEqualTo(409);
    }

    @Test
    void itIsOwnerOnlyEvenAdminsAreRefused() throws Exception {
        var other = http.register();
        String otherToken = http.login(other[1], "s3cret-pass");
        String adminToken = http.login("admin@wellness.local", "admin-test-pass");

        for (String path : new String[] {"/ai-consent", "/recommendation/explanation"}) {
            String method = path.equals("/ai-consent") ? "GET" : "POST";
            assertThat(http.call(method, base + path, otherToken, null).statusCode()).as("other user %s", path).isEqualTo(403);
            assertThat(http.call(method, base + path, adminToken, null).statusCode()).as("admin %s", path).isEqualTo(403);
            assertThat(http.call(method, base + path, null, null).statusCode()).as("anonymous %s", path).isEqualTo(401);
        }
    }
}
