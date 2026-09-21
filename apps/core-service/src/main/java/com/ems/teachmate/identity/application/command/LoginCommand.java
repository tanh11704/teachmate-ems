package com.ems.teachmate.identity.application.command;

import com.ems.teachmate.identity.domain.model.Workspace;

public record LoginCommand(String email, String password, Workspace workspace) {}
