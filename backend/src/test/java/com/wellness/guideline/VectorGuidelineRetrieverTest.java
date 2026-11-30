package com.wellness.guideline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.wellness.support.FakeEmbeddingClient;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.support.TransactionTemplate;

class VectorGuidelineRetrieverTest {

    @Test
    void aDatabaseProblemMeansNoGuidanceNotAFailedRequest() {
        TransactionTemplate transaction = mock(TransactionTemplate.class);
        when(transaction.execute(any())).thenThrow(new DataAccessResourceFailureException("down"));
        var retriever = new VectorGuidelineRetriever(mock(GuidelineRepository.class), new FakeEmbeddingClient(),
                transaction, new RagProperties(null, null));

        assertThat(retriever.retrieve("water", null)).isEmpty();
    }
}
