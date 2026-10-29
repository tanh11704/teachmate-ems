package com.ems.teachmate.guardian.application.query;

import com.ems.teachmate.guardian.domain.model.*;

public record StudentGuardianLinksView(
    java.util.List<GuardianInvitationView> invitations,
    java.util.List<GuardianLinkHistoryView> links) {}
