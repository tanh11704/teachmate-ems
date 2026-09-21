package com.ems.teachmate.identity.application.command;

import com.ems.teachmate.identity.domain.model.Workspace;

public record GoogleLoginCommand(String credential, Workspace workspace) {}
