package com.ems.teachmate.moderation.presentation.controller;

import com.ems.teachmate.moderation.application.command.SubmitAppealCommand;
import com.ems.teachmate.moderation.application.port.in.AppealUseCase;
import com.ems.teachmate.moderation.application.query.ModerationViews.MyAppeal;
import com.ems.teachmate.moderation.application.query.ModerationViews.MyDecision;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("${teachmate.api.prefix}/moderation/me/decisions")
@PreAuthorize("isAuthenticated()")
public class MyModerationController {
  private final AppealUseCase appeals;

  public MyModerationController(AppealUseCase appeals) {
    this.appeals = appeals;
  }

  @GetMapping
  List<MyDecision> listMyModerationDecisions(@AuthenticationPrincipal Jwt jwt) {
    return appeals.myDecisions(UUID.fromString(jwt.getSubject()));
  }

  @PostMapping("/{decisionId}/appeals")
  MyAppeal submitModerationAppeal(
      @AuthenticationPrincipal Jwt jwt,
      @PathVariable UUID decisionId,
      @RequestBody AppealRequest body) {
    return appeals.submitAppeal(
        new SubmitAppealCommand(UUID.fromString(jwt.getSubject()), decisionId, body.statement()));
  }

  record AppealRequest(String statement) {}
}
