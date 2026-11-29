package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ems.teachmate.notification.application.exception.NotificationRejectedException;
import com.ems.teachmate.notification.application.port.in.Notifications;
import com.ems.teachmate.notification.presentation.*;
import com.ems.teachmate.observability.CorrelationIdFilter;
import com.ems.teachmate.platform.presentation.ApiProtectionExceptionHandler;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/**
 * Focused MVC error-contract tests; security/filter and database coverage is in
 * NotificationApiTests.
 */
class NotificationProblemTests {
  private final Notifications notifications = mock(Notifications.class);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");

  private MockMvc mvc() {
    return MockMvcBuilders.standaloneSetup(new NotificationController(notifications))
        .addPlaceholderValue("teachmate.api.prefix", "/api/v1")
        .addFilters(new CorrelationIdFilter())
        .setControllerAdvice(
            new ApiProtectionExceptionHandler(), new NotificationExceptionHandler())
        .build();
  }

  private MockHttpServletRequestBuilder preference(String body) {
    return put("/api/v1/notifications/email-preference")
        .requestAttr("tenantContext", tenant)
        .header(CorrelationIdFilter.HEADER, "test")
        .contentType("application/json")
        .content(body);
  }

  @Test
  void validatesRequiredConsentAndMalformedBodyWithoutCallingApplication() throws Exception {
    mvc()
        .perform(preference("{}"))
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.errors[0].field").value("/emailOptIn"))
        .andExpect(jsonPath("$.correlationId", matchesPattern("test\\.[0-9a-f-]{36}")))
        .andExpect(
            header().string(CorrelationIdFilter.HEADER, matchesPattern("test\\.[0-9a-f-]{36}")));
    mvc()
        .perform(preference("not-json"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
    verifyNoInteractions(notifications);
  }

  @Test
  void rejectedDetailRemains404InsteadOfGlobal500() throws Exception {
    UUID id = UUID.randomUUID();
    when(notifications.detail(tenant, id)).thenThrow(new NotificationRejectedException(false));
    mvc()
        .perform(
            get("/api/v1/notifications/" + id)
                .requestAttr("tenantContext", tenant)
                .header(CorrelationIdFilter.HEADER, "test"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"))
        .andExpect(jsonPath("$.correlationId", matchesPattern("test\\.[0-9a-f-]{36}")))
        .andExpect(
            header().string(CorrelationIdFilter.HEADER, matchesPattern("test\\.[0-9a-f-]{36}")));
  }

  @Test
  void invalidPaginationReturnsFieldProblem() throws Exception {
    MvcResult result =
        mvc()
            .perform(get("/api/v1/notifications?page=-1").requestAttr("tenantContext", tenant))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.errors[0].field").value("/page"))
            .andExpect(jsonPath("$.correlationId").isNotEmpty())
            .andReturn();
    assertGeneratedCorrelation(result);
    verifyNoInteractions(notifications);
  }

  @Test
  void unsafeCorrelationHeaderAndMalformedBodyAreNotExposed() throws Exception {
    String privateValue = "private@example.invalid";
    MvcResult result =
        mvc()
            .perform(
                put("/api/v1/notifications/email-preference")
                    .requestAttr("tenantContext", tenant)
                    .header(CorrelationIdFilter.HEADER, privateValue)
                    .contentType("application/json")
                    .content("{\"emailOptIn\":\"" + privateValue + "\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
            .andExpect(jsonPath("$.correlationId").isNotEmpty())
            .andReturn();
    assertGeneratedCorrelation(result);
    assertThat(result.getResponse().getContentAsString())
        .doesNotContain(privateValue, "HttpMessageNotReadableException");
    verifyNoInteractions(notifications);
  }

  private void assertGeneratedCorrelation(MvcResult result) throws Exception {
    String correlationId = result.getResponse().getHeader(CorrelationIdFilter.HEADER);
    assertThat(correlationId).isNotNull();
    assertThat(UUID.fromString(correlationId).toString()).isEqualTo(correlationId);
    tools.jackson.databind.JsonNode body =
        new tools.jackson.databind.ObjectMapper()
            .readTree(result.getResponse().getContentAsString());
    assertThat(body.path("correlationId").asString()).isEqualTo(correlationId);
  }
}
