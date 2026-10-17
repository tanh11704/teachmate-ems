package com.ems.teachmate.curriculum.presentation.dto;

import java.util.UUID;

/** Without {@code parentId} a chapter is created; with it, a lesson under that chapter. */
public record CreateTopicRequest(UUID parentId, String name) {}
