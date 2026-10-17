package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.classroom.application.query.ClassroomView;
import java.util.List;

public record DiagnosticContext(
    boolean assignmentAvailable, String unavailableReason, List<ClassroomView> classrooms) {}
