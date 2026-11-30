package com.wellness.guideline;

import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Without PostgreSQL there is no vector search, so there is never any guidance (Null Object). */
@Component
@Profile("!postgres")
public class NoGuidelineRetriever implements GuidelineRetriever {

    @Override
    public List<GuidelineMatch> retrieve(String query, String dietType) {
        return List.of();
    }
}
