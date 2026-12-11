package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.port.out.ConceptSearchStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.ConceptSearchResult;
import com.ems.teachmate.curriculum.application.service.ConceptSearchService;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ConceptSearchServiceTests {
  private final ConceptSearchStore store = mock(ConceptSearchStore.class);
  private final SubjectStore subjects = mock(SubjectStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test");
  private final ConceptSearchService service = new ConceptSearchService(store, subjects, rbac);

  @Test
  void checksPermissionBeforeValidationAndLookup() {
    assertThatThrownBy(() -> service.search(tenant, null, "", 0))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    verifyNoInteractions(subjects, store);
  }

  @Test
  void rejectsInvalidParametersBeforeLookup() {
    allowRead();
    UUID subjectId = UUID.randomUUID();

    assertInvalid(null, "hàm", null, "/subjectId");
    assertInvalid(subjectId, null, null, "/q");
    assertInvalid(subjectId, "", null, "/q");
    assertInvalid(subjectId, " \t ", null, "/q");
    assertInvalid(subjectId, "a".repeat(161), null, "/q");
    assertInvalid(subjectId, "hàm", -1, "/limit");
    assertInvalid(subjectId, "hàm", 0, "/limit");
    assertInvalid(subjectId, "hàm", 51, "/limit");
    verifyNoInteractions(subjects, store);
  }

  @Test
  void missingSubjectDoesNotReachSearchStore() {
    allowRead();
    UUID subjectId = UUID.randomUUID();
    when(subjects.findById(tenant, subjectId)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.search(tenant, subjectId, "hàm", null))
        .isInstanceOf(CurriculumNotFoundException.class);
    verifyNoInteractions(store);
  }

  @Test
  void trimsSearchTextAndDefaultsToTwentyResults() {
    allowRead();
    Subject subject =
        Subject.create(
            tenant.tenantId(), "Toán", "Lớp 10", null, tenant.accountId(), Instant.EPOCH);
    ConceptSearchResult match =
        new ConceptSearchResult(
            UUID.randomUUID(),
            subject.id(),
            UUID.randomUUID(),
            "Chương 1",
            UUID.randomUUID(),
            "Bài 1",
            "Đạo hàm",
            null,
            "ACTIVE");
    List<ConceptSearchResult> matches = List.of(match);
    when(subjects.findById(tenant, subject.id())).thenReturn(Optional.of(subject));
    when(store.search(tenant, subject.id(), "ĐẠO HÀM", 20)).thenReturn(matches);

    assertThat(service.search(tenant, subject.id(), " \tĐẠO HÀM ", null)).isSameAs(matches);
  }

  private void allowRead() {
    when(rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
  }

  private void assertInvalid(UUID subjectId, String query, Integer limit, String pointer) {
    assertThatThrownBy(() -> service.search(tenant, subjectId, query, limit))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> {
              assertThat(exception.errorCode())
                  .isEqualTo(CurriculumErrorCode.CONCEPT_SEARCH_INVALID);
              assertThat(exception.field()).isEqualTo(pointer);
            });
  }
}
