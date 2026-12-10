package com.ems.teachmate.attempt.presentation.controller;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record StartAttemptRequest(@NotNull UUID assignmentId) {}
