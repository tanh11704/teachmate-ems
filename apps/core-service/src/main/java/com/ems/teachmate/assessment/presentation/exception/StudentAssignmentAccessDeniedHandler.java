package com.ems.teachmate.assessment.presentation.exception;

import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.authorization.method.MethodAuthorizationDeniedHandler;
import org.springframework.stereotype.Component;

@Component
public class StudentAssignmentAccessDeniedHandler implements MethodAuthorizationDeniedHandler {
  @Override
  public Object handleDeniedInvocation(MethodInvocation invocation, AuthorizationResult result) {
    throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
  }
}
