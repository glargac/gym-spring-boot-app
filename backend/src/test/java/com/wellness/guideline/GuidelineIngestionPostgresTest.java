package com.wellness.guideline;

import static com.wellness.support.TestHttp.field;
import static org.assertj.core.api.Assertions.assertThat;

import com.wellness.support.FakeEmbeddingClient;
import com.wellness.support.TestHttp;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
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
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/** Ingestion over real HTTP and a real PostgreSQL, with a fake embedding model. All guideline text is INVENTED. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "app.admin.initial-password=admin-test-pass",
        "app.jwt.secret=test-secret-test-secret-test-secret-123456"})
@ActiveProfiles({"test", "postgres"})
@Testcontainers(disabledWithoutDocker = true)
@Import(GuidelineIngestionPostgresTest.Fakes.class)
class GuidelineIngestionPostgresTest {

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

    private static final byte[] TEXT = "Invented guideline. Lentils and beans are useful sources of protein. "
            .repeat(30).getBytes(StandardCharsets.UTF_8);

    @LocalServerPort int port;
    @Autowired FakeEmbeddingClient embeddings;
    @Autowired JdbcClient jdbc;
    TestHttp http;
    String admin;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.sql("DELETE FROM guideline_document").update();
        embeddings.reset();
        http = new TestHttp(port);
        admin = http.login("admin@wellness.local", "admin-test-pass");
    }

    private HttpResponse<String> add(String query, String token, byte[] content) throws Exception {
        return http.upload("/api/admin/guidelines?" + query, token, "g.txt", "text/plain", content);
    }

    private long count(String table) {
        return jdbc.sql("SELECT COUNT(*) FROM " + table).query(Long.class).single();
    }

    @Test
    void storesTheDocumentWithItsChunksAndListsAndDeletesIt() throws Exception {
        var created = add("title=Plant%20protein&dietType=VEGAN", admin, TEXT);

        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        assertThat(field(created.body(), "dietType")).isEqualTo("VEGAN");
        assertThat(count("guideline_chunk")).isGreaterThan(1).isEqualTo(Long.parseLong(field(created.body(), "chunks")));
        assertThat(jdbc.sql("SELECT DISTINCT embedding_model FROM guideline_chunk").query(String.class).list())
                .containsExactly("fake-embedding");
        assertThat(embeddings.embedded).allMatch(t -> t.startsWith("Plant protein "));
        assertThat(http.call("GET", "/api/admin/guidelines", admin, null).body()).contains("Plant protein");

        String url = "/api/admin/guidelines/" + field(created.body(), "id");
        assertThat(http.call("DELETE", url, admin, null).statusCode()).isEqualTo(204);
        assertThat(count("guideline_chunk")).isZero();
        assertThat(http.call("DELETE", url, admin, null).statusCode()).isEqualTo(404);
    }

    @Test
    void theSameTextTwiceIsAConflictAndSpendsNoQuota() throws Exception {
        assertThat(add("title=A", admin, TEXT).statusCode()).isEqualTo(201);
        embeddings.embedded.clear();

        assertThat(add("title=B", admin, TEXT).statusCode()).isEqualTo(409);
        assertThat(embeddings.embedded).isEmpty();
        assertThat(count("guideline_document")).isEqualTo(1);
    }

    @Test
    void anUnknownDietOrBlankTitleOrBinaryFileIsRejected() throws Exception {
        assertThat(add("title=A&dietType=VEGNA", admin, TEXT).body()).contains("dietType");
        assertThat(add("title=%20", admin, TEXT).statusCode()).isEqualTo(400);
        assertThat(add("title=A", admin, new byte[] {0, 1, 2}).statusCode()).isEqualTo(400);
        assertThat(count("guideline_document")).isZero();
        assertThat(embeddings.embedded).isEmpty();
    }

    @Test
    void whenTheEmbeddingServiceFailsNothingIsStored() throws Exception {
        embeddings.failure = "boom";
        assertThat(add("title=A", admin, TEXT).statusCode()).isEqualTo(503);

        embeddings.failure = null;
        embeddings.available = false;
        assertThat(add("title=A", admin, TEXT).statusCode()).isEqualTo(503);
        assertThat(count("guideline_document")).isZero();
    }

    @Test
    void onlyAnAdminMayManageGuidelines() throws Exception {
        String user = http.login(http.register()[1], "s3cret-pass");

        assertThat(add("title=A", user, TEXT).statusCode()).isEqualTo(403);
        assertThat(add("title=A", null, TEXT).statusCode()).isEqualTo(401);
        assertThat(count("guideline_document")).isZero();
    }
}
