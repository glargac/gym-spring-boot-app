package com.wellness.guideline;

import java.sql.PreparedStatement;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Plain SQL instead of JPA: the vector type and its operators are PostgreSQL-specific, and Hibernate would add little
 * here. Only exists with the "postgres" profile, because H2 has no vector type.
 */
@Repository
@Profile("postgres")
public class GuidelineRepository {

    private static final String SUMMARY = """
            SELECT d.id, d.title, d.diet_type_code, d.created_at,
                   (SELECT COUNT(*) FROM guideline_chunk c WHERE c.document_id = d.id) AS chunks
            FROM guideline_document d
            """;

    private final JdbcClient jdbc;
    private final JdbcTemplate batch;

    public GuidelineRepository(JdbcClient jdbc, JdbcTemplate batch) {
        this.jdbc = jdbc;
        this.batch = batch;
    }

    public boolean existsByContentHash(String hash) {
        return jdbc.sql("SELECT COUNT(*) FROM guideline_document WHERE content_hash = :hash")
                .param("hash", hash).query(Long.class).single() > 0;
    }

    public long insertDocument(String title, String dietType, String hash) {
        return jdbc.sql("""
                        INSERT INTO guideline_document (title, diet_type_code, content_hash)
                        VALUES (:title, :diet, :hash) RETURNING id
                        """)
                .param("title", title).param("diet", dietType).param("hash", hash)
                .query(Long.class).single();
    }

    /** chunks and vectors are parallel lists: position i of one belongs to position i of the other. */
    public void insertChunks(long documentId, List<String> chunks, List<float[]> vectors, String model) {
        List<Integer> positions = IntStream.range(0, chunks.size()).boxed().toList();
        batch.batchUpdate("""
                INSERT INTO guideline_chunk (document_id, chunk_index, content, embedding, embedding_model)
                VALUES (?, ?, ?, CAST(? AS vector), ?)
                """, positions, positions.size(), (PreparedStatement statement, Integer i) -> {
            statement.setLong(1, documentId);
            statement.setInt(2, i);
            statement.setString(3, chunks.get(i));
            statement.setString(4, toVectorLiteral(vectors.get(i)));
            statement.setString(5, model);
        });
    }

    public List<GuidelineSummary> findAll() {
        return jdbc.sql(SUMMARY + " ORDER BY d.id DESC").query(GuidelineRepository::summary).list();
    }

    public Optional<GuidelineSummary> findById(long id) {
        return jdbc.sql(SUMMARY + " WHERE d.id = :id").param("id", id).query(GuidelineRepository::summary).optional();
    }

    /**
     * Nearest chunks by cosine distance. Must run inside a transaction (SET LOCAL ends with it).
     *
     * The WHERE clause is the hard rule (diet, same embedding model); similarity only orders what is allowed. The HNSW
     * index filters AFTER searching, which can leave fewer than "limit" rows; iterative scan (pgvector 0.8+) makes it
     * keep searching.
     */
    public List<GuidelineMatch> search(float[] query, String model, String dietType, int limit) {
        jdbc.sql("SET LOCAL hnsw.iterative_scan = strict_order").update();
        return jdbc.sql("""
                        SELECT d.id, d.title, c.chunk_index, c.content,
                               1 - (c.embedding <=> CAST(:query AS vector)) AS similarity
                        FROM guideline_chunk c JOIN guideline_document d ON d.id = c.document_id
                        WHERE c.embedding_model = :model
                          AND (d.diet_type_code IS NULL OR d.diet_type_code = CAST(:diet AS VARCHAR))
                        ORDER BY c.embedding <=> CAST(:query AS vector)
                        LIMIT :limit
                        """)
                .param("query", toVectorLiteral(query)).param("model", model).param("diet", dietType).param("limit", limit)
                .query((row, number) -> new GuidelineMatch(row.getLong("id"), row.getString("title"),
                        row.getInt("chunk_index"), row.getString("content"), row.getDouble("similarity")))
                .list();
    }

    /** The chunks go with it (ON DELETE CASCADE). @return false when there was no such document */
    public boolean delete(long id) {
        return jdbc.sql("DELETE FROM guideline_document WHERE id = :id").param("id", id).update() > 0;
    }

    private static GuidelineSummary summary(java.sql.ResultSet row, int number) throws java.sql.SQLException {
        return new GuidelineSummary(row.getLong("id"), row.getString("title"), row.getString("diet_type_code"),
                row.getInt("chunks"), row.getTimestamp("created_at").toLocalDateTime());
    }

    /** pgvector's text form: [0.1,0.2,...] */
    static String toVectorLiteral(float[] vector) {
        StringBuilder literal = new StringBuilder("[");
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                literal.append(',');
            }
            literal.append(vector[i]);
        }
        return literal.append(']').toString();
    }
}
