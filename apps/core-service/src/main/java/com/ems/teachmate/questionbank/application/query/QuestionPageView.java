package com.ems.teachmate.questionbank.application.query;

import java.util.List;

public record QuestionPageView(
    List<QuestionView> items,
    int page,
    int size,
    long totalItems,
    int totalPages,
    boolean hasNext) {}
