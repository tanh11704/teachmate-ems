package com.ems.teachmate.organization.application.query;

public record IssuedInvitationView(
    InvitationView invitation, String code, String acceptUrl, boolean emailDelivered) {}
