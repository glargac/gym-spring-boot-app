package com.wellness.guideline;

import com.wellness.embedding.EmbeddingClient;
import com.wellness.embedding.EmbeddingException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Profile("postgres")
@EnableConfigurationProperties(RagProperties.class)
public class VectorGuidelineRetriever implements GuidelineRetriever {

    private static final Logger log = LoggerFactory.getLogger(VectorGuidelineRetriever.class);

    private final GuidelineRepository guidelines;
    private final EmbeddingClient embeddings;
    private final TransactionTemplate transaction;
    private final RagProperties settings;

    public VectorGuidelineRetriever(GuidelineRepository guidelines, EmbeddingClient embeddings,
                                    TransactionTemplate transaction, RagProperties settings) {
        this.guidelines = guidelines;
        this.embeddings = embeddings;
        this.transaction = transaction;
        this.settings = settings;
    }

    @Override
    public List<GuidelineMatch> retrieve(String query, String dietType) {
        if (!embeddings.isAvailable()) {
            return List.of();
        }
        try {
            return nearest(query, dietType).stream()
                    .filter(m -> m.similarity() >= settings.minSimilarity())
                    .toList();
        } catch (EmbeddingException e) {
            log.warn("Guideline retrieval skipped: {}", e.getMessage()); // safe to log; never the query
            return List.of();
        } catch (DataAccessException | TransactionException e) {
            // type only: a database message can quote the statement and its values
            log.warn("Guideline retrieval skipped: database error ({})", e.getClass().getSimpleName());
            return List.of();
        }
    }

    /** The top-k closest chunks BEFORE the threshold. Also what the admin sees when tuning it. */
    List<GuidelineMatch> nearest(String query, String dietType) throws EmbeddingException {
        float[] vector = embeddings.embedQuery(query); // slow HTTP call, outside the transaction
        // one transaction so that the search setting and the query use the same connection
        return transaction.execute(status -> guidelines.search(vector, embeddings.model(), dietType, settings.topK()));
    }

    double minSimilarity() {
        return settings.minSimilarity();
    }
}
