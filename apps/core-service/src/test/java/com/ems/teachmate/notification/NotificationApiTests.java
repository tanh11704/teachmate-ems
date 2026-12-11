package com.ems.teachmate.notification;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.assessment.application.port.in.AssignmentEligibility;
import com.ems.teachmate.identity.application.port.in.AccountLookupUseCase;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.notification.application.port.out.NotificationStore;
import com.ems.teachmate.notification.domain.Notice;
import com.ems.teachmate.notification.domain.NotificationType;
import com.ems.teachmate.observability.CorrelationIdFilter;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest(properties = "teachmate.notification.mail.enabled=false")
class NotificationApiTests {
  @Autowired WebApplicationContext context;
  @Autowired FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter;
  @Autowired NotificationStore store;
  @MockitoBean AccountLookupUseCase accounts;
  @MockitoBean RbacStore rbac;
  @MockitoBean AssignmentEligibility eligibility;
  private MockMvc mvc;
  private UUID student, personal, workspace, assignment, id;

  @BeforeEach
  void setup() {
    // webAppContextSetup does not install servlet FilterRegistrationBeans automatically.
    // Exercise the same correlation filter that precedes security in the running application.
    mvc =
        MockMvcBuilders.webAppContextSetup(context)
            .addFilters(correlationIdFilter.getFilter())
            .apply(springSecurity())
            .build();
    student = UUID.randomUUID();
    personal = UUID.randomUUID();
    workspace = UUID.randomUUID();
    assignment = UUID.randomUUID();
    id = UUID.randomUUID();
    when(rbac.hasEffectivePermission(student, personal, "OWN_PROGRESS_READ")).thenReturn(true);
    when(accounts.activeAccount(student))
        .thenReturn(
            Optional.of(
                new AccountLookupUseCase.AccountSummary(student, "test@example.invalid", "Test")));
    when(accounts.hasActiveRoleAndPermission(student, personal, "STUDENT", "OWN_PROGRESS_READ"))
        .thenReturn(true);
    when(eligibility.check(eq(student), eq(assignment), any()))
        .thenReturn(
            new AssignmentEligibility.Eligibility(
                AssignmentEligibility.Reason.ELIGIBLE,
                workspace,
                UUID.randomUUID(),
                Instant.EPOCH,
                Instant.EPOCH,
                AssignmentEligibility.Window.CLOSED));
    store.insert(
        new Notice(
            id,
            UUID.randomUUID(),
            workspace,
            student,
            assignment,
            Instant.EPOCH,
            null,
            Notice.DeliveryStatus.SKIPPED,
            0));
  }

  private RequestPostProcessor actor() {
    return jwt()
        .jwt(
            token ->
                token
                    .subject(student.toString())
                    .claim("memberships", List.of(personal.toString())));
  }

  private ResultMatcher correlatedProblem() {
    return result -> {
      String correlationId = result.getResponse().getHeader(CorrelationIdFilter.HEADER);
      assertThat(correlationId).isNotBlank();
      tools.jackson.databind.JsonNode body =
          new tools.jackson.databind.ObjectMapper()
              .readTree(result.getResponse().getContentAsString());
      assertThat(body.path("correlationId").asString()).isEqualTo(correlationId);
    };
  }

  @Test
  void requiresAuthenticationTenantAndCurrentPermission() throws Exception {
    mvc.perform(get("/api/v1/notifications"))
        .andExpect(status().isUnauthorized())
        .andExpect(correlatedProblem());
    mvc.perform(get("/api/v1/notifications").with(actor()))
        .andExpect(status().isBadRequest())
        .andExpect(correlatedProblem());
    mvc.perform(get("/api/v1/notifications").with(actor()).header("X-Tenant-Id", UUID.randomUUID()))
        .andExpect(status().isForbidden())
        .andExpect(correlatedProblem());
    when(rbac.hasEffectivePermission(student, personal, "OWN_PROGRESS_READ")).thenReturn(false);
    mvc.perform(get("/api/v1/notifications").with(actor()).header("X-Tenant-Id", personal))
        .andExpect(status().isForbidden())
        .andExpect(correlatedProblem());
  }

  @Test
  void onlyOwnNotificationIsVisibleAndReadIsIdempotent() throws Exception {
    UUID otherId = UUID.randomUUID();
    store.insert(
        new Notice(
            otherId,
            UUID.randomUUID(),
            workspace,
            UUID.randomUUID(),
            assignment,
            Instant.EPOCH,
            null,
            Notice.DeliveryStatus.SKIPPED,
            0));
    mvc.perform(get("/api/v1/notifications").with(actor()).header("X-Tenant-Id", personal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1));
    mvc.perform(
            get("/api/v1/notifications/" + otherId).with(actor()).header("X-Tenant-Id", personal))
        .andExpect(status().isNotFound())
        .andExpect(correlatedProblem());
    for (int i = 0; i < 2; i++)
      mvc.perform(
              put("/api/v1/notifications/" + id + "/read")
                  .with(actor())
                  .header("X-Tenant-Id", personal))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.data.readAt").isNotEmpty());
    when(eligibility.check(eq(student), eq(assignment), any()))
        .thenReturn(
            new AssignmentEligibility.Eligibility(
                AssignmentEligibility.Reason.ENROLLMENT_INACTIVE, null, null, null, null, null));
    mvc.perform(get("/api/v1/notifications/" + id).with(actor()).header("X-Tenant-Id", personal))
        .andExpect(status().isNotFound())
        .andExpect(correlatedProblem());
  }

  @Test
  void moderationInboxUsesStoredContentAndReadsWithoutTenantOrAssignmentEligibility()
      throws Exception {
    UUID notice = UUID.randomUUID();
    store.insert(
        new Notice(
            notice,
            UUID.randomUUID(),
            workspace,
            student,
            null,
            Instant.EPOCH,
            null,
            Notice.DeliveryStatus.SKIPPED,
            0,
            NotificationType.MODERATION,
            "Báo cáo của bạn đã được xử lý",
            "Cảm ơn bạn đã giúp giữ TeachMate an toàn."));
    String base = "/api/v1/moderation/me/notices";
    mvc.perform(get(base).with(actor()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].kind").value("MODERATION"))
        .andExpect(jsonPath("$.data.items[0].title").value("Báo cáo của bạn đã được xử lý"))
        .andExpect(
            jsonPath("$.data.items[0].body").value("Cảm ơn bạn đã giúp giữ TeachMate an toàn."))
        .andExpect(jsonPath("$.data.items[0].emailStatus").value("SKIPPED"));
    mvc.perform(get(base + "/" + id).with(actor())).andExpect(status().isNotFound());
    mvc.perform(get(base + "/" + notice).with(actor())).andExpect(status().isOk());
    mvc.perform(put(base + "/" + notice + "/read").with(actor()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.readAt").isNotEmpty());
    verifyNoInteractions(eligibility);
    mvc.perform(get("/api/v1/notifications/" + id).with(actor()).header("X-Tenant-Id", personal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.kind").value("ASSIGNMENT"))
        .andExpect(jsonPath("$.data.title").value(Notice.TITLE))
        .andExpect(jsonPath("$.data.body").value(Notice.BODY));
  }

  @Test
  void validatesPreferenceAndPaginationWithSafeProblems() throws Exception {
    mvc.perform(
            put("/api/v1/notifications/email-preference")
                .with(actor())
                .header(CorrelationIdFilter.HEADER, "notification-validation-test")
                .header("X-Tenant-Id", personal)
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[0].field").value("/emailOptIn"))
        .andExpect(
            jsonPath(
                "$.correlationId", matchesPattern("notification-validation-test\\.[0-9a-f-]{36}")))
        .andExpect(
            header()
                .string(
                    CorrelationIdFilter.HEADER,
                    matchesPattern("notification-validation-test\\.[0-9a-f-]{36}")));
    mvc.perform(
            put("/api/v1/notifications/email-preference")
                .with(actor())
                .header("X-Tenant-Id", personal)
                .contentType("application/json")
                .content("not-json"))
        .andExpect(status().isBadRequest())
        .andExpect(correlatedProblem());
    mvc.perform(get("/api/v1/notifications?page=-1").with(actor()).header("X-Tenant-Id", personal))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(correlatedProblem());
    mvc.perform(
            get("/api/v1/notifications/email-preference")
                .with(actor())
                .header("X-Tenant-Id", personal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.emailOptIn").value(false));
  }

  @Test
  void accountPreferenceEndpointChecksLiveMembershipAndValidatesChannels() throws Exception {
    when(accounts.hasActiveMembership(student, personal)).thenReturn(true);
    mvc.perform(
            get("/api/v1/notifications/preferences").with(actor()).header("X-Tenant-Id", personal))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.length()").value(4));
    mvc.perform(
            put("/api/v1/notifications/preferences/MODERATION")
                .with(actor())
                .header("X-Tenant-Id", personal)
                .contentType("application/json")
                .content("{\"inApp\":false,\"email\":false}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.errors[0].field").value("/type"));
    mvc.perform(
            put("/api/v1/notifications/preferences/RESULT")
                .with(actor())
                .header("X-Tenant-Id", personal)
                .contentType("application/json")
                .content("{\"inApp\":false,\"email\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.type").value("RESULT"));
    mvc.perform(
            put("/api/v1/notifications/preferences/RESULT")
                .with(actor())
                .header("X-Tenant-Id", personal)
                .contentType("application/json")
                .content("{\"email\":true}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(correlatedProblem());
    mvc.perform(
            get("/api/v1/notifications/preferences")
                .with(actor())
                .header("X-Tenant-Id", UUID.randomUUID()))
        .andExpect(status().isForbidden());
    when(accounts.hasActiveMembership(student, personal)).thenReturn(false);
    mvc.perform(
            put("/api/v1/notifications/preferences/ASSIGNMENT")
                .with(actor())
                .header("X-Tenant-Id", personal)
                .contentType("application/json")
                .content("{\"inApp\":false,\"email\":true}"))
        .andExpect(status().isForbidden())
        .andExpect(correlatedProblem());
  }
}
