package com.ems.teachmate.identity.presentation.controller;

import com.ems.teachmate.identity.application.command.CreateAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.ExchangeAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.port.in.AuthUseCase;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AuthSession;
import com.ems.teachmate.identity.application.query.AuthorizationRedirect;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import com.ems.teachmate.identity.domain.model.Portal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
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
        new RegisterAccountCommand(request.email(), request.password(), request.intent()));
  }

  @PostMapping("/login")
  AuthSession login(@Valid @RequestBody LoginRequest request) {
    return auth.login(new LoginCommand(request.email(), request.password()));
  }

  @PostMapping("/google")
  AuthSession google(@Valid @RequestBody GoogleLoginRequest request) {
    return auth.loginWithGoogle(new GoogleLoginCommand(request.credential(), request.intent()));
  }

  @GetMapping("/me")
  @PreAuthorize("hasAuthority('PERMISSION_ACCOUNT_READ')")
  AccountView me(@AuthenticationPrincipal Jwt jwt) {
    return auth.getCurrentAccount(UUID.fromString(jwt.getSubject()));
  }

  @PostMapping("/authorization-codes")
  @PreAuthorize("hasAuthority('PERMISSION_PORTAL_ACCESS')")
  AuthorizationRedirect authorize(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AuthorizationCodeRequest request) {
    return auth.createAuthorizationCode(
        new CreateAuthorizationCodeCommand(
            UUID.fromString(jwt.getSubject()), request.portal(), request.redirectUri()));
  }

  @PostMapping("/token")
  AuthSession exchange(@Valid @RequestBody AuthorizationCodeExchangeRequest request) {
    return auth.exchangeAuthorizationCode(
        new ExchangeAuthorizationCodeCommand(request.code(), request.redirectUri()));
  }

  record RegisterRequest(
      @NotBlank @Email @Size(max = 254) String email,
      @NotBlank String password,
      @NotNull OnboardingIntent intent) {
    @Override
    public String toString() {
      return "RegisterRequest[email=" + email + ", password=<redacted>, intent=" + intent + "]";
    }
  }

  record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
    @Override
    public String toString() {
      return "LoginRequest[email=" + email + ", password=<redacted>]";
    }
  }

  record GoogleLoginRequest(@NotBlank String credential, @NotNull OnboardingIntent intent) {
    @Override
    public String toString() {
      return "GoogleLoginRequest[credential=<redacted>, intent=" + intent + "]";
    }
  }

  record AuthorizationCodeRequest(
      @NotNull Portal portal, @NotBlank @Size(max = 512) String redirectUri) {}

  record AuthorizationCodeExchangeRequest(
      @NotBlank @Size(max = 128) String code, @NotBlank @Size(max = 512) String redirectUri) {}
}
