package com.ems.teachmate.identity.application.query;

import java.util.UUID;

public record AccessControlChangeQuery(
    UUID targetAccountId, String roleCode, int limit, AccessControlChangeCursor cursor) {}
