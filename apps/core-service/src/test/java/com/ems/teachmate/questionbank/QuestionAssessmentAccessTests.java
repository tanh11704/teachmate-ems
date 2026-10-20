package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.questionbank.application.command.AssessmentSnapshotPermission;
import com.ems.teachmate.questionbank.application.port.out.AssessmentAccessVerifier;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.infrastructure.config.QuestionAssessmentAccessConfiguration;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class QuestionAssessmentAccessTests {
  private final ApplicationContextRunner runner =
      new ApplicationContextRunner()
          .withConfiguration(AutoConfigurations.of(QuestionAssessmentAccessConfiguration.class));

  @Test
  void missingAssessmentModuleRejectsEveryPermissionEvenWithManufacturedIdentifiers() {
    runner.run(
        context -> {
          AssessmentAccessVerifier verifier = context.getBean(AssessmentAccessVerifier.class);
          TenantContext forged =
              new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "negative-test");
          for (AssessmentSnapshotPermission permission : AssessmentSnapshotPermission.values())
            assertThatThrownBy(
                    () -> verifier.verify(forged, UUID.randomUUID(), UUID.randomUUID(), permission))
                .isInstanceOf(QuestionAccessDeniedException.class);
        });
  }

  @Test
  void authoritativeVerifierReplacesFallbackWithoutAmbiguousBeans() {
    AssessmentAccessVerifier authoritative = mock(AssessmentAccessVerifier.class);
    runner
        .withBean(AssessmentAccessVerifier.class, () -> authoritative)
        .run(
            context ->
                assertThat(context.getBean(AssessmentAccessVerifier.class))
                    .isSameAs(authoritative));
  }
}
