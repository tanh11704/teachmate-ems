package com.ems.teachmate.identity.domain.model;

public record RoleDefinition(
    String code, String name, String description, Portal portal, boolean systemRole) {}
