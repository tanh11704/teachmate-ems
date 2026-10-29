package com.ems.teachmate.assessment.application.query;

import java.util.UUID;

public record ItemRef(UUID questionId, int version) {}
