package com.wellness.guideline;

import java.time.LocalDateTime;

/** @param dietType null = applies to every diet */
public record GuidelineSummary(long id, String title, String dietType, int chunks, LocalDateTime createdAt) {}
