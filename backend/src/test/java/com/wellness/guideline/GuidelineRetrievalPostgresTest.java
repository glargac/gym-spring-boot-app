package com.wellness.guideline;

import static org.assertj.core.api.Assertions.assertThat;

import com.wellness.support.FakeEmbeddingClient;
import com.wellness.support.TestHttp;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Retrieval on a real PostgreSQL. The fake model scores by SHARED WORDS, so these tests check filtering, ordering,
 * limits and failure handling, not the quality of a real model. All guideline text is INVENTED.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.admin.initial-password=admin-test-pass",
        "app.jwt.secret=test-secret-test-secret-test-secret-123456",
        "app.rag.top-k=2",
        "app.rag.min-similarity=0.3"})
@ActiveProfiles({"test", "postgres"})
@Testcontainers(disabledWithoutDocker = true)
@Import(GuidelineRetrievalPostgresTest.Fakes.class)
class GuidelineRetrievalPostgresTest {

    @TestConfiguration
    static class Fakes {
        @Bean
        @Primary
        FakeEmbeddingClient fakeEmbeddings() {
            return new FakeEmbeddingClient();
        }
    }

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    @LocalServerPort int port;
    @Autowired FakeEmbeddingClient embeddings;
    @Autowired GuidelineService ingestion;
    @Autowired GuidelineRetriever retriever;
    @Autowired JdbcClient jdbc;

    @BeforeEach
    void clean() {
        jdbc.sql("DELETE FROM guideline_document").update();
        embeddings.reset();
    }

    private void add(String title, String diet, String text) {
        ingestion.ingest(title, diet, new MockMultipartFile("file", "g.txt", "text/plain", text.getBytes()));
    }

    private List<String> titles(String query, String diet) {
        return retriever.retrieve(query, diet).stream().map(GuidelineMatch::title).toList();
    }

    @Test
    void neverReturnsAnotherDietsGuidanceHoweverSimilar() {
        add("Meat", "STANDARD", "protein breakfast ideas");           // the best match
        add("Plants", "VEGAN", "protein breakfast with soy");
        add("General", null, "protein breakfast water");

        assertThat(titles("protein breakfast ideas", "VEGAN")).containsExactlyInAnyOrder("Plants", "General");
        assertThat(titles("protein breakfast ideas", null)).containsExactly("General");
    }

    @Test
    void ordersBySimilarityKeepsTopKAndDropsWeakMatches() {
        add("Best", null, "alpha beta gamma delta");
        add("Second", null, "alpha beta other words");
        add("Third", null, "alpha something else entirely here");
        add("Noise", null, "unrelated content only");

        List<GuidelineMatch> found = retriever.retrieve("alpha beta gamma delta", null);

        assertThat(found).extracting(GuidelineMatch::title).containsExactly("Best", "Second");
        assertThat(found.get(0).similarity()).isGreaterThan(found.get(1).similarity());
        assertThat(retriever.retrieve("zulu yankee xray", null)).isEmpty(); // best available is still not good enough
    }

    @Test
    void ignoresVectorsMadeByAnotherModel() {
        add("Old", null, "alpha beta");
        jdbc.sql("UPDATE guideline_chunk SET embedding_model = 'old-model'").update();

        assertThat(titles("alpha beta", null)).isEmpty();
    }

    @Test
    void degradesToNoGuidanceWhenTheModelFailsOrIsMissing() {
        add("A", null, "alpha beta");

        embeddings.failure = "boom";
        assertThat(titles("alpha beta", null)).isEmpty();
        embeddings.failure = null;
        embeddings.available = false;
        assertThat(titles("alpha beta", null)).isEmpty();
    }

    @Test
    void theAdminSearchShowsScoresAndIsClosedToOthers() throws Exception {
        add("Weak", null, "alpha many other different words in this sentence indeed");
        var http = new TestHttp(port);
        String admin = http.login("admin@wellness.local", "admin-test-pass");
        String user = http.login(http.register()[1], "s3cret-pass");
        String url = "/api/admin/guidelines/search?q=alpha";

        var found = http.call("GET", url, admin, null);
        assertThat(found.statusCode()).isEqualTo(200);
        assertThat(found.body()).contains("\"minSimilarity\":0.3", "Weak", "similarity"); // shown although below the threshold
        assertThat(http.call("GET", url, user, null).statusCode()).isEqualTo(403);
        assertThat(http.call("GET", "/api/admin/guidelines/search?q=%20", admin, null).statusCode()).isEqualTo(400);
        embeddings.failure = "boom";
        assertThat(http.call("GET", url, admin, null).statusCode()).isEqualTo(503);
    }
}
