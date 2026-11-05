package com.ems.teachmate.curriculum.presentation.dto;

import java.util.List;
import java.util.UUID;

/** Lists every sibling in the new order: chapters when {@code parentId} is null, else lessons. */
public record ReorderTopicsRequest(UUID parentId, List<UUID> topicIds) {}
