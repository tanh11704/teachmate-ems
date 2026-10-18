package com.ems.teachmate.classroom.application.query;

import java.util.List;

public record EnrollmentPageView(
    List<EnrollmentView> items,
    int page,
    int size,
    long totalItems,
    int totalPages,
    boolean hasNext) {}
