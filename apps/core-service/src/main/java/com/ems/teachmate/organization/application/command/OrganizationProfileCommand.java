package com.ems.teachmate.organization.application.command;

public record OrganizationProfileCommand(
    String name,
    String slug,
    String description,
    String contactEmail,
    String phone,
    String website,
    String address,
    java.util.UUID logoMediaId) {}
