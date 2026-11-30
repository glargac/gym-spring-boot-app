package com.wellness.guideline;

import com.wellness.embedding.EmbeddingException;
import com.wellness.web.InvalidFieldException;
import com.wellness.web.ServiceUnavailableException;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin tool to check retrieval quality: shows the scores, including those the threshold would drop. */
@RestController
@RequestMapping("/api/admin/guidelines/search")
@Profile("postgres")
public class GuidelineSearchController {

    private static final int MAX_QUERY = 500;

    private final VectorGuidelineRetriever retriever;

    public GuidelineSearchController(VectorGuidelineRetriever retriever) {
        this.retriever = retriever;
    }

    public record Result(double minSimilarity, List<GuidelineMatch> matches) {}

    @GetMapping
    public Result search(@RequestParam("q") String query, @RequestParam(name = "dietType", required = false) String dietType) {
        if (query.isBlank() || query.length() > MAX_QUERY) {
            throw new InvalidFieldException("q", "A query of 1 to " + MAX_QUERY + " characters is required");
        }
        try {
            return new Result(retriever.minSimilarity(), retriever.nearest(query, dietType));
        } catch (EmbeddingException e) {
            // here an empty list would mislead the admin, so the failure is reported
            throw new ServiceUnavailableException("The embedding service is not available right now");
        }
    }
}
