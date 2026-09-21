package com.ems.teachmate.identity.presentation.controller;

import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.port.in.AuthUseCase;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AuthSession;
import com.ems.teachmate.identity.domain.model.Workspace;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/auth")
@RequiredArgsConstructor
public class AuthController {
  private final AuthUseCase auth;

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.CREATED)
  AuthSession register(@Valid @RequestBody RegisterRequest request) {
    return auth.register(
        new RegisterAccountCommand(request.email(), request.password(), request.workspace()));
  }

  @PostMapping("/login")
  AuthSession login(@Valid @RequestBody LoginRequest request) {
    return auth.login(new LoginCommand(request.email(), request.password(), request.workspace()));
  }

  @PostMapping("/google")
  AuthSession google(@Valid @RequestBody GoogleLoginRequest request) {
    return auth.loginWithGoogle(new GoogleLoginCommand(request.credential(), request.workspace()));
  }

  @GetMapping("/me")
  AccountView me(@AuthenticationPrincipal Jwt jwt) {
    return auth.getCurrentAccount(UUID.fromString(jwt.getSubject()));
  }

  record RegisterRequest(
      @NotBlank @Email @Size(max = 254) String email,
      @NotBlank String password,
      @NotNull Workspace workspace) {
    @Override
    public String toString() {
      return "RegisterRequest[email="
          + email
          + ", password=<redacted>, workspace="
          + workspace
          + "]";
    }
  }

  record LoginRequest(
      @NotBlank @Email String email, @NotBlank String password, @NotNull Workspace workspace) {
    @Override
    public String toString() {
      return "LoginRequest[email=" + email + ", password=<redacted>, workspace=" + workspace + "]";
    }
  }

  record GoogleLoginRequest(@NotBlank String credential, @NotNull Workspace workspace) {
    @Override
    public String toString() {
      return "GoogleLoginRequest[credential=<redacted>, workspace=" + workspace + "]";
    }
  }
}
