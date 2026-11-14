package com.ems.teachmate.questionbank;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.application.service.QuestionCandidateService;
import com.ems.teachmate.questionbank.domain.exception.QuestionAccessDeniedException;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class QuestionCandidateServiceTests {
  private final QuestionStore store = mock(QuestionStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final QuestionCandidateService service = new QuestionCandidateService(store, rbac);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "candidate-test");
  private final CandidateCriteria criteria =
      new CandidateCriteria(UUID.randomUUID(), CognitiveLevel.VAN_DUNG);

  private Question question(QuestionLifecycle lifecycle, String guide, UUID author) {
    return new Question(
        UUID.randomUUID(),
        tenant.tenantId(),
        author,
        "Nội dung",
        QuestionType.ESSAY,
        List.of(),
        null,
        null,
        guide,
        "Toán",
        60,
        CognitiveLevel.VAN_DUNG,
        lifecycle,
        QuestionVisibility.PRIVATE,
        null,
        null,
        null,
        null,
        null,
        null,
        1,
        List.of(),
        List.of(),
        Instant.now(),
        Instant.now());
  }

  @Test
  void requiresCurrentContentReadEvenForEmptyCriteria() {
    assertThatThrownBy(() -> service.candidates(tenant, List.of()))
        .isInstanceOf(QuestionAccessDeniedException.class);
    verifyNoInteractions(store);
  }

  @Test
  void filtersInvalidAnswersUnreadableAndUndistributableAndReportsTruncation() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    Question eligible = question(QuestionLifecycle.READY, "Hướng dẫn", tenant.accountId());
    when(store.findDistributableCandidates(
            tenant.tenantId(),
            tenant.accountId(),
            criteria.conceptId(),
            criteria.cognitiveLevel(),
            1001))
        .thenReturn(
            List.of(
                question(QuestionLifecycle.DRAFT, "Hướng dẫn", tenant.accountId()),
                question(QuestionLifecycle.READY, "", tenant.accountId()),
                question(QuestionLifecycle.READY, "Hướng dẫn", UUID.randomUUID()),
                eligible));
    CandidatePool pool = service.candidates(tenant, List.of(criteria)).getFirst();
    assertThat(pool.questions()).containsExactly(new QuestionVersionRef(eligible.id(), 1));
    assertThat(pool.truncated()).isFalse();
    List<Question> many =
        IntStream.range(0, 1001)
            .mapToObj(i -> question(QuestionLifecycle.READY, "Hướng dẫn", tenant.accountId()))
            .toList();
    when(store.findDistributableCandidates(
            tenant.tenantId(),
            tenant.accountId(),
            criteria.conceptId(),
            criteria.cognitiveLevel(),
            1001))
        .thenReturn(many);
    CandidatePool truncated = service.candidates(tenant, List.of(criteria)).getFirst();
    assertThat(truncated.truncated()).isTrue();
    assertThat(truncated.questions()).hasSize(1000);
  }
}
