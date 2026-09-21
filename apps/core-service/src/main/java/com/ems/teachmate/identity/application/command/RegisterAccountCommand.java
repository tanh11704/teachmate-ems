package com.ems.teachmate.identity.application.command;

import com.ems.teachmate.identity.domain.model.Workspace;

public record RegisterAccountCommand(String email, String password, Workspace workspace) {}
