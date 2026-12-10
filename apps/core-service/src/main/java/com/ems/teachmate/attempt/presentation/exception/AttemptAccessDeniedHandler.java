package com.ems.teachmate.attempt.presentation.exception;

import com.ems.teachmate.attempt.domain.exception.AttemptError;
import com.ems.teachmate.attempt.domain.exception.AttemptException;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.MethodAuthorizationDeniedHandler;
import org.springframework.stereotype.Component;

@Component
public class AttemptAccessDeniedHandler implements MethodAuthorizationDeniedHandler {
  @Override
  public Object handleDeniedInvocation(MethodInvocation invocation, AuthorizationResult result) {
    throw new AttemptException(AttemptError.ASSESSMENT_ACCESS_DENIED);
  }
}
