package com.ems.teachmate.assessment.application.query;

import com.ems.teachmate.assessment.domain.model.AssessmentBlueprint;
import java.util.*;

public record BlueprintView(
    AssessmentBlueprint blueprint,
    int itemsVersion,
    Map<UUID, ConceptLabel> labels,
    List<Integer> availableCounts,
    BlueprintGeneration latestGeneration) {}
