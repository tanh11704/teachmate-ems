package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.AssessmentAssignment;
import java.util.*;

public record AssignmentView(AssessmentAssignment assignment, List<UUID> lateJoinerEnrollmentIds) {}
