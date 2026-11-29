package com.wellness.healthdoc;

import static com.wellness.support.TestHttp.field;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.wellness.support.Pdfs;
import com.wellness.support.TestHttp;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * The whole feature over real HTTP. Extraction is asynchronous, so tests poll the status (Awaitility) instead of
 * sleeping a fixed time. Own in-memory database: these tests commit data. All documents here are INVENTED.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.datasource.url=jdbc:h2:mem:healthdoctest;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
        "app.admin.initial-password=admin-test-pass",
        "app.jwt.secret=test-secret-test-secret-test-secret-123456"})
class HealthDocumentHttpTest {

    private static final byte[] CHECKUP = ("Invented check-up\nBlood pressure: 118/76\n"
            + "Note: lower back injury, avoid heavy deadlifts\n").getBytes(StandardCharsets.UTF_8);

    @LocalServerPort int port;
    TestHttp http;
    String[] user;       // {id, email}
    String token;
    String base;         // /api/users/{id}

    @BeforeEach
    void setUp() throws Exception {
        http = new TestHttp(port);
        user = http.register();
        token = http.login(user[1], "s3cret-pass");
        base = "/api/users/" + user[0];
    }

    private void grantConsent() throws Exception {
        assertThat(http.call("PUT", base + "/health-consent", token, null).statusCode()).isEqualTo(200);
    }

    private String awaitFinalStatus(String documentId) {
        String[] status = new String[1];
        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(100)).until(() -> {
            status[0] = field(http.call("GET", base + "/health-documents/" + documentId, token, null).body(), "status");
            return !status[0].equals("PROCESSING");
        });
        return status[0];
    }

    @Test
    void uploadIsRefusedUntilTheUserGivesConsent() throws Exception {
        var consentStatus = http.call("GET", base + "/health-consent", token, null);
        assertThat(field(consentStatus.body(), "granted")).isEqualTo("false");

        var refused = http.upload(base + "/health-documents", token, "checkup.txt", "text/plain", CHECKUP);
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(refused.body()).contains("Consent");
    }

    @Test
    void aTextFileIsExtractedInTheBackgroundAndReadBack() throws Exception {
        grantConsent();

        var accepted = http.upload(base + "/health-documents", token, "checkup.txt", "text/plain", CHECKUP);
        assertThat(accepted.statusCode()).isEqualTo(202); // accepted, NOT finished
        assertThat(accepted.body()).doesNotContain("\"uploadedAt\":null"); // the timestamp is already there
        String id = field(accepted.body(), "id");

        assertThat(awaitFinalStatus(id)).isEqualTo("TEXT_EXTRACTED");
        var detail = http.call("GET", base + "/health-documents/" + id, token, null);
        assertThat(detail.body()).contains("lower back injury", "Blood pressure: 118/76");
    }

    @Test
    void aPdfIsExtractedToo() throws Exception {
        grantConsent();
        byte[] pdf = Pdfs.withText("Invented check-up", "Cholesterol: 190 mg/dL", "Knee ligament tear in 2024");

        var accepted = http.upload(base + "/health-documents", token, "checkup.pdf", "application/pdf", pdf);
        assertThat(accepted.statusCode()).isEqualTo(202);
        String id = field(accepted.body(), "id");

        assertThat(awaitFinalStatus(id)).isEqualTo("TEXT_EXTRACTED");
        assertThat(http.call("GET", base + "/health-documents/" + id, token, null).body())
                .contains("Cholesterol: 190 mg/dL", "Knee ligament tear in 2024");
    }

    @Test
    void aScannedPdfEndsAsFailedWithAReason() throws Exception {
        grantConsent();

        var accepted = http.upload(base + "/health-documents", token, "scan.pdf", "application/pdf", Pdfs.blank());
        String id = field(accepted.body(), "id");

        assertThat(awaitFinalStatus(id)).isEqualTo("FAILED");
        assertThat(http.call("GET", base + "/health-documents/" + id, token, null).body()).contains("OCR");
    }

    @Test
    void theContentDecidesNotTheFilenameOrTheDeclaredType() throws Exception {
        grantConsent();
        byte[] binary = new byte[512];
        new java.util.Random(7).nextBytes(binary);

        // pretends to be a PDF in both name and Content-Type
        var fake = http.upload(base + "/health-documents", token, "report.pdf", "application/pdf", binary);

        assertThat(fake.statusCode()).isEqualTo(400);
        assertThat(fake.body()).contains("Unsupported file");
    }

    @Test
    void emptyAndOversizedFilesAreRejectedWithClearErrors() throws Exception {
        grantConsent();

        assertThat(http.upload(base + "/health-documents", token, "empty.txt", "text/plain", new byte[0]).statusCode()).isEqualTo(400);

        byte[] tooBig = new byte[6 * 1024 * 1024];
        java.util.Arrays.fill(tooBig, (byte) 'a');
        var big = http.upload(base + "/health-documents", token, "big.txt", "text/plain", tooBig);
        assertThat(big.statusCode()).isEqualTo(413);
        assertThat(big.body()).contains("larger than 5 MB");
    }

    @Test
    void healthDocumentsBelongToTheirOwnerAndEvenAdminsCannotReadThem() throws Exception {
        grantConsent();
        String id = field(http.upload(base + "/health-documents", token, "c.txt", "text/plain", CHECKUP).body(), "id");
        awaitFinalStatus(id);

        // another ordinary user
        var other = http.register();
        String otherToken = http.login(other[1], "s3cret-pass");
        assertThat(http.call("GET", base + "/health-documents", otherToken, null).statusCode()).isEqualTo(403);
        assertThat(http.call("GET", base + "/health-documents/" + id, otherToken, null).statusCode()).isEqualTo(403);
        // and through their OWN url the id of someone else's document is simply "not found"
        assertThat(http.call("GET", "/api/users/" + other[0] + "/health-documents/" + id, otherToken, null).statusCode()).isEqualTo(404);

        // an admin may manage catalogs and read preferences, but not health documents or consent
        String adminToken = http.login("admin@wellness.local", "admin-test-pass");
        assertThat(http.call("GET", base + "/health-documents", adminToken, null).statusCode()).isEqualTo(403);
        assertThat(http.call("GET", base + "/health-consent", adminToken, null).statusCode()).isEqualTo(403);

        // anonymous
        assertThat(http.call("GET", base + "/health-documents", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void theUserCanDeleteOneDocumentOrEverything() throws Exception {
        grantConsent();
        String first = field(http.upload(base + "/health-documents", token, "a.txt", "text/plain", CHECKUP).body(), "id");
        String second = field(http.upload(base + "/health-documents", token, "b.txt", "text/plain", CHECKUP).body(), "id");
        awaitFinalStatus(first);
        awaitFinalStatus(second);

        assertThat(http.call("DELETE", base + "/health-documents/" + first, token, null).statusCode()).isEqualTo(204);
        assertThat(http.call("GET", base + "/health-documents/" + first, token, null).statusCode()).isEqualTo(404);
        assertThat(http.call("GET", base + "/health-documents", token, null).body()).contains("b.txt").doesNotContain("a.txt");

        assertThat(http.call("DELETE", base + "/health-documents", token, null).statusCode()).isEqualTo(204);
        assertThat(http.call("GET", base + "/health-documents", token, null).body()).isEqualTo("[]");
    }

    @Test
    void revokingConsentStopsFurtherUploads() throws Exception {
        grantConsent();
        assertThat(http.upload(base + "/health-documents", token, "a.txt", "text/plain", CHECKUP).statusCode()).isEqualTo(202);

        var revoked = http.call("DELETE", base + "/health-consent", token, null);
        assertThat(field(revoked.body(), "granted")).isEqualTo("false");
        assertThat(http.upload(base + "/health-documents", token, "b.txt", "text/plain", CHECKUP).statusCode()).isEqualTo(409);

        grantConsent(); // the user can change their mind
        assertThat(http.upload(base + "/health-documents", token, "c.txt", "text/plain", CHECKUP).statusCode()).isEqualTo(202);
    }

    @Test
    void filenamesAreReducedToAHarmlessLabel() {
        assertThat(HealthDocumentService.safeName("C:\\fakepath\\..\\secret\\checkup.pdf")).isEqualTo("checkup.pdf");
        assertThat(HealthDocumentService.safeName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(HealthDocumentService.safeName("   ")).isEqualTo("document");
        assertThat(HealthDocumentService.safeName(null)).isEqualTo("document");
        assertThat(HealthDocumentService.safeName("x".repeat(400))).hasSize(255);
    }
}
