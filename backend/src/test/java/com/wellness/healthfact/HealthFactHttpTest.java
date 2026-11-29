package com.wellness.healthfact;

import static com.wellness.support.TestHttp.field;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.wellness.support.Pdfs;
import com.wellness.support.TestHttp;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The whole facts flow over real HTTP, on its own in-memory database. All documents are INVENTED. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:healthfacttest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "app.admin.initial-password=admin-test-pass",
        "app.jwt.secret=test-secret-test-secret-test-secret-123456"})
class HealthFactHttpTest {

    private static final byte[] CHECKUP = ("""
            Invented check-up
            - Blood pressure: 128/84 mmHg (slightly elevated)
            - Total cholesterol: 214 mg/dL (borderline high)
            - Lower back injury (L4-L5 disc protrusion), diagnosed 2025. Avoid heavy spinal loading.
            - Mild right knee pain after running, no ligament tear confirmed.
            - No known food allergies.
            """).getBytes(StandardCharsets.UTF_8); // 5 facts: 2 measurements, 2 injuries, 1 restriction (allergy is negated)

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort int port;
    @Autowired HealthFactService factService;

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
        assertThat(http.call("PUT", base + "/health-consent", token, null).statusCode()).isEqualTo(200);
    }

    // ------------------------------------------------ helpers ------------------------------------------------

    private String uploadAndWait(String name, byte[] content, String type) throws Exception {
        String id = field(http.upload(base + "/health-documents", token, name, type, content).body(), "id");
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(100)).until(() ->
                !field(http.call("GET", base + "/health-documents/" + id, token, null).body(), "status").equals("PROCESSING"));
        return id;
    }

    private JsonNode facts() throws Exception {
        return JSON.readTree(http.call("GET", base + "/health-facts", token, null).body());
    }

    private List<JsonNode> factsWithStatus(String status) throws Exception {
        List<JsonNode> out = new ArrayList<>();
        facts().forEach(f -> {
            if (f.get("status").asString().equals(status)) {
                out.add(f);
            }
        });
        return out;
    }

    private long idOf(String label) throws Exception {
        for (JsonNode f : facts()) {
            if (f.get("label").asString().equals(label)) {
                return f.get("id").asLong();
            }
        }
        throw new AssertionError("no fact labelled " + label + " in " + facts());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return http.call("POST", base + path, token, body);
    }

    // ------------------------------------------------ tests ------------------------------------------------

    @Test
    void uploadingADocumentProposesFactsAndNothingIsConfirmedYet() throws Exception {
        String documentId = uploadAndWait("checkup.txt", CHECKUP, "text/plain");

        JsonNode all = facts();
        assertThat(all).hasSize(5);
        assertThat(factsWithStatus("PROPOSED")).hasSize(5); // a machine suggested them: nobody has agreed yet
        assertThat(factsWithStatus("CONFIRMED")).isEmpty();
        assertThat(all.get(0).get("source").asString()).isEqualTo("EXTRACTED");
        assertThat(all.get(0).get("documentId").asString()).isEqualTo(documentId);
        assertThat(all.get(0).get("documentFilename").asString()).isEqualTo("checkup.txt");

        // the services that will feed the rules engine see NOTHING until the user confirms
        assertThat(factService.confirmed(Long.valueOf(user[0]))).isEmpty();
    }

    @Test
    void theUserConfirmsRejectsAndChangesTheirMind() throws Exception {
        uploadAndWait("checkup.txt", CHECKUP, "text/plain");
        long back = idOf("Lower back injury or pain");
        long knee = idOf("Knee injury or pain");

        assertThat(field(post("/health-facts/" + back + "/confirm", null).body(), "status")).isEqualTo("CONFIRMED");
        assertThat(field(post("/health-facts/" + knee + "/reject", null).body(), "status")).isEqualTo("REJECTED");
        assertThat(factService.confirmed(Long.valueOf(user[0]))).extracting(HealthFact::getLabel)
                .containsExactly("Lower back injury or pain");

        // changed their mind about both
        assertThat(field(post("/health-facts/" + knee + "/confirm", null).body(), "status")).isEqualTo("CONFIRMED");
        assertThat(field(post("/health-facts/" + back + "/reject", null).body(), "status")).isEqualTo("REJECTED");
        assertThat(factService.confirmed(Long.valueOf(user[0]))).extracting(HealthFact::getLabel)
                .containsExactly("Knee injury or pain");
    }

    @Test
    void confirmAllConfirmsTheProposedOnesButLeavesRejectedOnesRejected() throws Exception {
        String documentId = uploadAndWait("checkup.txt", CHECKUP, "text/plain");
        post("/health-facts/" + idOf("Knee injury or pain") + "/reject", null);

        var response = post("/health-facts/confirm-all?documentId=" + documentId, null);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(factsWithStatus("CONFIRMED")).hasSize(4);
        assertThat(factsWithStatus("REJECTED")).hasSize(1); // the user's earlier decision is respected
        assertThat(factsWithStatus("PROPOSED")).isEmpty();
    }

    @Test
    void theUserCanCorrectAWrongProposal() throws Exception {
        uploadAndWait("checkup.txt", CHECKUP, "text/plain");
        long knee = idOf("Knee injury or pain");

        var edited = http.call("PUT", base + "/health-facts/" + knee, token, """
                {"category":"INJURY","bodyArea":"ANKLE","label":"Right ankle sprain","detail":"Corrected by me"}""");

        assertThat(edited.statusCode()).isEqualTo(200);
        assertThat(edited.body()).contains("Right ankle sprain", "ANKLE", "Corrected by me");
        assertThat(field(edited.body(), "status")).isEqualTo("PROPOSED"); // editing is not confirming
    }

    @Test
    void anInjuryNeedsABodyAreaOtherwiseItCouldNeverProtectAnything() throws Exception {
        var refused = http.call("POST", base + "/health-facts", token, """
                {"category":"INJURY","label":"Something hurts"}""");

        assertThat(refused.statusCode()).isEqualTo(400);
        assertThat(refused.body()).contains("bodyArea");

        var generalOk = http.call("POST", base + "/health-facts", token, """
                {"category":"INJURY","bodyArea":"GENERAL","label":"Something hurts"}""");
        assertThat(generalOk.statusCode()).isEqualTo(201);
    }

    @Test
    void aFactTypedByHandStartsConfirmedButStillNeedsConsent() throws Exception {
        var created = http.call("POST", base + "/health-facts", token, """
                {"category":"INJURY","bodyArea":"SHOULDER","label":"Left shoulder surgery","detail":"2023"}""");

        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(field(created.body(), "status")).isEqualTo("CONFIRMED");
        assertThat(field(created.body(), "source")).isEqualTo("MANUAL");
        assertThat(created.body()).contains("\"documentId\":null");

        http.call("DELETE", base + "/health-consent", token, null); // withdraw permission
        var refused = http.call("POST", base + "/health-facts", token, """
                {"category":"ALLERGY","label":"Peanuts"}""");
        assertThat(refused.statusCode()).isEqualTo(409);
        // but viewing and deleting never need consent: withdrawing must not trap the user's data
        assertThat(http.call("GET", base + "/health-facts", token, null).statusCode()).isEqualTo(200);
    }

    @Test
    void invalidRequestsAreRejectedWithFieldErrors() throws Exception {
        var blank = http.call("POST", base + "/health-facts", token, """
                {"category":"ALLERGY","label":"  "}""");
        assertThat(blank.statusCode()).isEqualTo(400);
        assertThat(blank.body()).contains("label");

        var badEnum = http.call("POST", base + "/health-facts", token, """
                {"category":"WEATHER","label":"x"}""");
        assertThat(badEnum.statusCode()).isEqualTo(400);
    }

    @Test
    void factsBelongToTheirOwnerEvenAdminsCannotReadThem() throws Exception {
        uploadAndWait("checkup.txt", CHECKUP, "text/plain");
        long someFact = idOf("Knee injury or pain");

        var other = http.register();
        String otherToken = http.login(other[1], "s3cret-pass");
        assertThat(http.call("GET", base + "/health-facts", otherToken, null).statusCode()).isEqualTo(403);
        // through their OWN url, someone else's fact id is simply "not found"
        assertThat(http.call("POST", "/api/users/" + other[0] + "/health-facts/" + someFact + "/confirm", otherToken, null).statusCode())
                .isEqualTo(404);

        String adminToken = http.login("admin@wellness.local", "admin-test-pass");
        assertThat(http.call("GET", base + "/health-facts", adminToken, null).statusCode()).isEqualTo(403);
        assertThat(http.call("GET", base + "/health-facts", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void deletingTheDocumentDeletesTheFactsFoundInItButNotTheOnesTypedByHand() throws Exception {
        String documentId = uploadAndWait("checkup.txt", CHECKUP, "text/plain");
        http.call("POST", base + "/health-facts", token, """
                {"category":"ALLERGY","label":"Peanuts"}""");
        assertThat(facts()).hasSize(6);

        assertThat(http.call("DELETE", base + "/health-documents/" + documentId, token, null).statusCode()).isEqualTo(204);

        JsonNode remaining = facts();
        assertThat(remaining).hasSize(1);
        assertThat(remaining.get(0).get("label").asString()).isEqualTo("Peanuts");
    }

    @Test
    void findingFactsAgainKeepsDecisionsAndDoesNotDuplicate() throws Exception {
        String documentId = uploadAndWait("checkup.txt", CHECKUP, "text/plain");
        post("/health-facts/" + idOf("Knee injury or pain") + "/reject", null);
        post("/health-facts/" + idOf("Blood pressure") + "/confirm", null);

        var refreshed = post("/health-facts/refresh?documentId=" + documentId, null);

        assertThat(refreshed.statusCode()).isEqualTo(200);
        assertThat(facts()).hasSize(5); // same five, none duplicated, none brought back
        assertThat(factsWithStatus("REJECTED")).extracting(f -> f.get("label").asString()).containsExactly("Knee injury or pain");
        assertThat(factsWithStatus("CONFIRMED")).extracting(f -> f.get("label").asString()).containsExactly("Blood pressure");
        assertThat(factsWithStatus("PROPOSED")).hasSize(3);
    }

    @Test
    void findingFactsAgainRecreatesProposalsThatWereDeletedAndNeedsConsent() throws Exception {
        String documentId = uploadAndWait("checkup.txt", CHECKUP, "text/plain");
        http.call("DELETE", base + "/health-facts/" + idOf("Total cholesterol"), token, null);
        assertThat(facts()).hasSize(4);

        assertThat(post("/health-facts/refresh?documentId=" + documentId, null).statusCode()).isEqualTo(200);
        assertThat(facts()).hasSize(5); // the deleted one is proposed again

        http.call("DELETE", base + "/health-consent", token, null);
        assertThat(post("/health-facts/refresh?documentId=" + documentId, null).statusCode()).isEqualTo(409);
        assertThat(post("/health-facts/refresh?documentId=999999", null).statusCode()).isIn(404, 409);
    }

    @Test
    void deleteOneAndDeleteAll() throws Exception {
        uploadAndWait("checkup.txt", CHECKUP, "text/plain");
        long id = idOf("Blood pressure");

        assertThat(http.call("DELETE", base + "/health-facts/" + id, token, null).statusCode()).isEqualTo(204);
        assertThat(facts()).hasSize(4);
        assertThat(http.call("DELETE", base + "/health-facts/" + id, token, null).statusCode()).isEqualTo(404);

        assertThat(http.call("DELETE", base + "/health-facts", token, null).statusCode()).isEqualTo(204);
        assertThat(facts()).isEmpty();
    }

    @Test
    void aDocumentThatFailedToExtractProposesNothing() throws Exception {
        String documentId = uploadAndWait("scan.pdf", Pdfs.blank(), "application/pdf");

        assertThat(field(http.call("GET", base + "/health-documents/" + documentId, token, null).body(), "status")).isEqualTo("FAILED");
        assertThat(facts()).isEmpty();
    }
}
