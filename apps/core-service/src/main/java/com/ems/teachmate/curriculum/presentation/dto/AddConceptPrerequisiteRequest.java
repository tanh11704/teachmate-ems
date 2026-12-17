package com.ems.teachmate.curriculum.presentation.dto;

import java.util.UUID;

public record AddConceptPrerequisiteRequest(UUID prerequisiteId, String source) {}
