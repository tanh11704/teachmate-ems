package com.ems.teachmate.identity.application.query;

import java.util.List;

public record AccessControlChangeViewPage(
    List<AccessControlChangeView> items, AccessControlChangeCursor nextCursor) {}
