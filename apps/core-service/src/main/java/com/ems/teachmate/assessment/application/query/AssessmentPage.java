package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.Assessment;
import java.util.List;

public record AssessmentPage(List<Assessment> items, AssessmentCursor nextCursor) {}
