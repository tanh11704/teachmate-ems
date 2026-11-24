package com.ems.teachmate.subscription.presentation.exception;

import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.subscription.domain.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class EntitlementExceptionHandler {
  @ExceptionHandler({
    PlanFeatureNotIncludedException.class,
    PlanQuotaReachedException.class,
    EntitlementUnavailableException.class,
    SubscriptionNotApplicableException.class
  })
  ResponseEntity<ProblemDetail> business(RuntimeException exception, HttpServletRequest request) {
    int status;
    String code;
    if (exception instanceof PlanFeatureNotIncludedException) {
      status = 403;
      code = "PLAN_FEATURE_NOT_INCLUDED";
    } else if (exception instanceof PlanQuotaReachedException) {
      status = 409;
      code = "PLAN_QUOTA_REACHED";
    } else if (exception instanceof SubscriptionNotApplicableException) {
      status = 422;
      code = "SUBSCRIPTION_NOT_APPLICABLE";
    } else {
      status = 503;
      code = "ENTITLEMENT_UNAVAILABLE";
    }
    ProblemDetail detail =
        ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status), exception.getMessage());
    detail.setType(
        URI.create("https://teachmate.example/problems/" + code.toLowerCase(Locale.ROOT)));
    detail.setTitle("Yêu cầu không hợp lệ");
    detail.setProperty("code", code);
    detail.setProperty("correlationId", request.getAttribute(CorrelationIdFilter.ATTRIBUTE));
    if (exception instanceof PlanFeatureNotIncludedException feature)
      detail.setProperty("feature", feature.feature().name());
    if (exception instanceof PlanQuotaReachedException quota) {
      detail.setProperty("quota", quota.quota().name());
      detail.setProperty("limit", quota.limit());
      detail.setProperty("used", quota.used());
    }
    if (exception instanceof SubscriptionNotApplicableException)
      detail.setProperty(
          "errors",
          java.util.List.of(
              new SubscriptionExceptionHandler.FieldViolation(
                  "/subscriberKind", code, exception.getMessage())));
    return ResponseEntity.status(status).body(detail);
  }
}
