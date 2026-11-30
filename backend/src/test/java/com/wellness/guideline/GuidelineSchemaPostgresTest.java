package com.wellness.guideline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * The guideline tables on a REAL PostgreSQL with pgvector: H2 has no vector type, so it cannot test any of this.
 *
 * "test" keeps the developer's secrets file out; "postgres" adds the Postgres-only migrations. @ServiceConnection
 * points the datasource at the container, never at the development database.
 * Without Docker these tests are SKIPPED (not failed): check the "Skipped" count of the build.
 * Each test is rolled back.
 */
@SpringBootTest
@ActiveProfiles({"test", "postgres"})
@Testcontainers(disabledWithoutDocker = true)
@Transactional
class GuidelineSchemaPostgresTest {

    private static final int DIMENSIONS = 768;

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));

    @Autowired JdbcClient jdbc;

    @Test
    void ordersChunksByCosineDistance() {
        long document = insertDocument("a", null);
        insertChunk(document, 0, "unrelated", vector(0, 1));
        insertChunk(document, 1, "same direction", vector(5, 0)); // longer vector, same angle: cosine ignores length
        insertChunk(document, 2, "halfway", vector(1, 1));

        List<String> nearest = jdbc.sql("SELECT content FROM guideline_chunk ORDER BY embedding <=> CAST(:query AS vector)")
                .param("query", vector(1, 0))
                .query(String.class)
                .list();

        assertThat(nearest).containsExactly("same direction", "halfway", "unrelated");
    }

    @Test
    void dietFilterExcludesACloserChunkOfAnotherDiet() {
        String insertDiet = "INSERT INTO diet_type (code, name) VALUES (:code, :code)";
        jdbc.sql(insertDiet).param("code", "TEST_PLANT").update();
        jdbc.sql(insertDiet).param("code", "TEST_MEAT").update();
        insertChunk(insertDocument("a", "TEST_MEAT"), 0, "meat advice", vector(1, 0)); // the closest one
        insertChunk(insertDocument("b", "TEST_PLANT"), 0, "plant advice", vector(1, 1));
        insertChunk(insertDocument("c", null), 0, "general advice", vector(0, 1));

        List<String> found = jdbc.sql("""
                        SELECT c.content FROM guideline_chunk c JOIN guideline_document d ON d.id = c.document_id
                        WHERE d.diet_type_code IS NULL OR d.diet_type_code = :diet
                        ORDER BY c.embedding <=> CAST(:query AS vector)
                        """)
                .param("diet", "TEST_PLANT")
                .param("query", vector(1, 0))
                .query(String.class)
                .list();

        assertThat(found).containsExactly("plant advice", "general advice");
    }

    @Test
    void rejectsAVectorOfTheWrongLength() {
        long document = insertDocument("a", null);

        assertThatThrownBy(() -> insertChunk(document, 0, "short", "[1,0,0]"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("expected 768 dimensions");
    }

    @Test
    void rejectsTheSameTextTwice() {
        insertDocument("a", null);

        assertThatThrownBy(() -> insertDocument("a", null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void refusesToDeleteADietTypeThatStillHasGuidelines() {
        jdbc.sql("INSERT INTO diet_type (code, name) VALUES ('TEST_PLANT', 'Plant')").update();
        insertDocument("a", "TEST_PLANT");

        assertThatThrownBy(() -> jdbc.sql("DELETE FROM diet_type WHERE code = 'TEST_PLANT'").update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingADocumentDeletesItsChunks() {
        long document = insertDocument("a", null);
        insertChunk(document, 0, "text", vector(1, 0));

        jdbc.sql("DELETE FROM guideline_document WHERE id = :id").param("id", document).update();

        assertThat(jdbc.sql("SELECT COUNT(*) FROM guideline_chunk").query(Long.class).single()).isZero();
    }

    @Test
    void hasTheCosineHnswIndex() {
        String definition = jdbc.sql("SELECT indexdef FROM pg_indexes WHERE indexname = 'idx_guideline_chunk_embedding'")
                .query(String.class)
                .single();

        assertThat(definition).contains("hnsw").contains("vector_cosine_ops");
    }

    private long insertDocument(String hashSeed, String dietType) {
        return jdbc.sql("""
                        INSERT INTO guideline_document (title, diet_type_code, content_hash)
                        VALUES (:title, :diet, :hash) RETURNING id
                        """)
                .param("title", "Guideline " + hashSeed)
                .param("diet", dietType)
                .param("hash", hashSeed.repeat(64))
                .query(Long.class)
                .single();
    }

    private void insertChunk(long document, int index, String content, String embedding) {
        jdbc.sql("""
                        INSERT INTO guideline_chunk (document_id, chunk_index, content, embedding, embedding_model)
                        VALUES (:document, :index, :content, CAST(:embedding AS vector), 'test-model')
                        """)
                .param("document", document)
                .param("index", index)
                .param("content", content)
                .param("embedding", embedding)
                .update();
    }

    /** A 768-long vector in pgvector's text form where only the first two numbers matter: easy to reason about. */
    private static String vector(int x, int y) {
        return IntStream.range(0, DIMENSIONS)
                .mapToObj(i -> i == 0 ? String.valueOf(x) : i == 1 ? String.valueOf(y) : "0")
                .collect(Collectors.joining(",", "[", "]"));
    }
}
