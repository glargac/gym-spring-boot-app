package com.wellness.support;

import com.wellness.guideline.GuidelineMatch;
import com.wellness.guideline.GuidelineRetriever;
import java.util.ArrayList;
import java.util.List;

/** Returns whatever the test puts in "matches" and remembers what was asked. */
public class FakeGuidelineRetriever implements GuidelineRetriever {

    public final List<GuidelineMatch> matches = new ArrayList<>();
    public final List<String> queries = new ArrayList<>();
    public final List<String> diets = new ArrayList<>();

    public void reset() {
        matches.clear();
        queries.clear();
        diets.clear();
    }

    public void add(String title, String content) {
        matches.add(new GuidelineMatch(matches.size() + 1, title, 0, content, 0.8));
    }

    @Override
    public List<GuidelineMatch> retrieve(String query, String dietType) {
        queries.add(query);
        diets.add(dietType);
        return List.copyOf(matches);
    }
}
