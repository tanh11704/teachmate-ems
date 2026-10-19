package com.ems.teachmate.curriculum.presentation.dto;

import java.util.UUID;

/** Omitted fields stay unchanged; a new {@code parentId} moves a lesson to that chapter. */
public record UpdateTopicRequest(String name, UUID parentId) {}
