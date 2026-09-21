package com.ems.teachmate.identity.application.port.in;

import com.ems.teachmate.identity.application.command.GoogleLoginCommand;
import com.ems.teachmate.identity.application.command.LoginCommand;
import com.ems.teachmate.identity.application.command.RegisterAccountCommand;
import com.ems.teachmate.identity.application.query.AccountView;
import com.ems.teachmate.identity.application.query.AuthSession;
import java.util.UUID;

public interface AuthUseCase {
  AuthSession register(RegisterAccountCommand command);

  AuthSession login(LoginCommand command);

  AuthSession loginWithGoogle(GoogleLoginCommand command);

  AccountView getCurrentAccount(UUID accountId);
}
