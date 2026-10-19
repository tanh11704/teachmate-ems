package com.ems.teachmate.curriculum.presentation.dto;

/** Business validation lives in the domain model, so this request carries no Bean Validation. */
public record SaveSubjectRequest(String name, String gradeLevel, String framework) {}
