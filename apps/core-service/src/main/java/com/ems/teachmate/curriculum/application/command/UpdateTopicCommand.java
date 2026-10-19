package com.ems.teachmate.curriculum.application.command;

import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

/** Null fields are left unchanged; a new {@code parentId} moves a lesson to that chapter. */
public record UpdateTopicCommand(TenantContext tenant, UUID topicId, String name, UUID parentId) {}
