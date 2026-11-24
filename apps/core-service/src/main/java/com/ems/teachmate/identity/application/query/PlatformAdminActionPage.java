package com.ems.teachmate.identity.application.query;

import com.ems.teachmate.identity.domain.model.*;
import java.util.*;

public record PlatformAdminActionPage(
    List<PlatformAdminActionView> items, PlatformAdminActionCursor nextCursor) {}
