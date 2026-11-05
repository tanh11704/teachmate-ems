package com.ems.teachmate.guardian.application.query;

import com.ems.teachmate.guardian.domain.model.*;

public record IssuedGuardianInvitationView(
    GuardianInvitationView invitation, boolean emailDelivered) {}
