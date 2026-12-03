package com.ems.teachmate.assessment.application.query;

import java.util.List;

public record StudentAssignmentPage(
    List<StudentAssignmentView> items,
    int page,
    int size,
    long totalItems,
    int totalPages,
    boolean hasNext) {}
