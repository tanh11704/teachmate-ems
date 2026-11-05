package com.ems.teachmate.identity.application.command;

import com.ems.teachmate.identity.domain.model.Portal;
import java.util.UUID;

public record CreateAuthorizationCodeCommand(UUID accountId, Portal portal, String redirectUri) {}
