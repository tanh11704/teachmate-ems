package com.ems.teachmate.identity.presentation.controller;

import com.ems.teachmate.identity.application.command.ConfirmEmailCommand;
import com.ems.teachmate.identity.application.command.CreateAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.ExchangeAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.port.in.AuthUseCase;
import com.ems.teachmate.identity.application.port.in.SessionUseCase;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AuthSession;
import com.ems.teachmate.identity.application.query.AuthorizationRedirect;
import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import com.ems.teachmate.identity.application.query.RegistrationAccepted;
import com.ems.teachmate.identity.domain.model.OnboardingIntent;
import com.ems.teachmate.identity.domain.model.Portal;
import com.ems.teachmate.identity.infrastructure.security.web.RefreshTokenCookieFactory;
import com.ems.teachmate.media.application.port.in.ProfileMediaUseCase;
import com.ems.teachmate.media.domain.model.MediaPurpose;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("${teachmate.api.prefix}/auth")
@RequiredArgsConstructor
public class AuthController {
  private final AuthUseCase auth;
  private final SessionUseCase sessions;
  private final RefreshTokenCookieFactory refreshCookies;
  private final ProfileMediaUseCase profileMedia;

  @PostMapping("/register")
  @ResponseStatus(HttpStatus.ACCEPTED)
  RegistrationAccepted register(@Valid @RequestBody RegisterRequest request) {
    auth.register(
        new RegisterAccountCommand(request.email(), request.password(), request.intent()));
    return new RegistrationAccepted("VERIFY_EMAIL");
  }

  @PostMapping("/email-verifications/confirm")
  ResponseEntity<AuthSession> confirmEmail(@Valid @RequestBody ConfirmEmailRequest request) {
    return response(
        auth.confirmEmail(new ConfirmEmailCommand(request.token(), request.password())),
        HttpStatus.OK);
  }

  @PostMapping("/email-verifications/resend")
  @ResponseStatus(HttpStatus.ACCEPTED)
  RegistrationAccepted resendVerification(@Valid @RequestBody ResendVerificationRequest request) {
    auth.resendVerification(request.email());
    return new RegistrationAccepted("VERIFY_EMAIL");
  }

  record ConfirmEmailRequest(@NotBlank @Size(max = 128) String token, @NotBlank String password) {
    @Override
    public String toString() {
      return "ConfirmEmailRequest[credentials=<redacted>]";
    }
  }

  record ResendVerificationRequest(@NotBlank @Email @Size(max = 254) String email) {}

  @PostMapping("/login")
  ResponseEntity<AuthSession> login(@Valid @RequestBody LoginRequest request) {
    return response(
        auth.login(new LoginCommand(request.email(), request.password())), HttpStatus.OK);
  }

  @PostMapping("/google")
  ResponseEntity<AuthSession> google(@Valid @RequestBody GoogleLoginRequest request) {
    return response(
        auth.loginWithGoogle(new GoogleLoginCommand(request.credential(), request.intent())),
        HttpStatus.OK);
  }

  @GetMapping("/me")
  @PreAuthorize("hasAuthority('PERMISSION_ACCOUNT_READ')")
  AccountView me(@AuthenticationPrincipal Jwt jwt) {
    return auth.getCurrentAccount(UUID.fromString(jwt.getSubject()));
  }

  @PutMapping("/me/avatar")
  @PreAuthorize("hasAuthority('PERMISSION_ACCOUNT_READ')")
  AccountView updateAvatar(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AvatarRequest request) {
    UUID accountId = UUID.fromString(jwt.getSubject());
    if (request.mediaId() != null)
      profileMedia.requireAssignable(
          accountId, null, request.mediaId(), MediaPurpose.ACCOUNT_AVATAR);
    return auth.updateAvatar(accountId, request.mediaId());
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
  ResponseEntity<AuthSession> exchange(
      @Valid @RequestBody AuthorizationCodeExchangeRequest request) {
    return response(
        auth.exchangeAuthorizationCode(
            new ExchangeAuthorizationCodeCommand(request.code(), request.redirectUri())),
        HttpStatus.OK);
  }

  @PostMapping("/refresh")
  ResponseEntity<AuthSession> refresh(HttpServletRequest request) {
    return response(sessions.refresh(refreshCookies.read(request)), HttpStatus.OK);
  }

  @PostMapping("/logout")
  ResponseEntity<Void> logout(HttpServletRequest request) {
    sessions.logout(refreshCookies.read(request));
    return ResponseEntity.noContent()
        .header(HttpHeaders.SET_COOKIE, refreshCookies.clear().toString())
        .build();
  }

  private ResponseEntity<AuthSession> response(IssuedAuthSession issued, HttpStatus status) {
    return ResponseEntity.status(status)
        .header(
            HttpHeaders.SET_COOKIE,
            refreshCookies.issue(issued.refreshToken(), issued.refreshTokenExpiresAt()).toString())
        .body(issued.session());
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

  @PutMapping("/me/display-name")
  @PreAuthorize("hasAuthority('PERMISSION_ACCOUNT_READ')")
  AccountView updateDisplayName(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DisplayNameRequest request) {
    return auth.updateDisplayName(UUID.fromString(jwt.getSubject()), request.displayName());
  }

  record DisplayNameRequest(
      @NotBlank(message = "Vui lòng nhập tên hiển thị.")
          @Size(max = 100, message = "Tên hiển thị tối đa 100 ký tự.")
          String displayName) {}

  record AvatarRequest(UUID mediaId) {}
}
