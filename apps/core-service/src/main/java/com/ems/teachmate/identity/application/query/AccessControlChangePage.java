package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.AccessControlChange;
import java.util.List;

public record AccessControlChangePage(
    List<AccessControlChange> items, AccessControlChangeCursor nextCursor) {}
