package com.ems.teachmate.classroom.domain.model;

import java.util.List;

public record EnrollmentPage(
    List<Enrollment> items, int page, int size, long totalItems, int totalPages, boolean hasNext) {}
