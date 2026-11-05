package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.identity.application.command.ConfirmEmailCommand;
import com.ems.teachmate.identity.application.command.CreateAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.ExchangeAuthorizationCodeCommand;
import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AuthorizationRedirect;
import com.ems.teachmate.identity.application.query.IssuedAuthSession;
import java.util.UUID;

public interface AuthUseCase {
  void register(RegisterAccountCommand command);

  IssuedAuthSession confirmEmail(ConfirmEmailCommand command);

  void resendVerification(String email);

  IssuedAuthSession login(LoginCommand command);

  IssuedAuthSession loginWithGoogle(GoogleLoginCommand command);

  AccountView getCurrentAccount(UUID accountId);

  AccountView updateDisplayName(UUID accountId, String displayName);

  AccountView updateAvatar(UUID accountId, UUID mediaId);

  AuthorizationRedirect createAuthorizationCode(CreateAuthorizationCodeCommand command);

  IssuedAuthSession exchangeAuthorizationCode(ExchangeAuthorizationCodeCommand command);
}
