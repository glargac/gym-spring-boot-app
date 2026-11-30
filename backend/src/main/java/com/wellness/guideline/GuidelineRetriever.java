package com.wellness.guideline;

import java.util.List;

/**
 * "Give me the guidance that is relevant to this." Retrieval is an extra: an empty list is a normal answer, and the
 * caller carries on without guidelines.
 */
public interface GuidelineRetriever {

    /**
     * @param query    what to look for. It is sent to the embedding provider, so it must hold NO personal or health data
     * @param dietType the user's diet code: only guidance for this diet or for every diet is returned; null = only the latter
     */
    List<GuidelineMatch> retrieve(String query, String dietType);
}
