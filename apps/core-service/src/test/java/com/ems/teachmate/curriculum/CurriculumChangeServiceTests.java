package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.CurriculumChangePage;
import com.ems.teachmate.curriculum.application.service.CurriculumChangeService;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class CurriculumChangeServiceTests {
  private static final Instant NOW = Instant.parse("2026-11-01T00:00:00Z");
  private static final TenantContext READER =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "curriculum-history-test");
  private final CurriculumChangeStore changes = mock(CurriculumChangeStore.class);
  private final SubjectStore subjects = mock(SubjectStore.class);
  private final ConceptStore concepts = mock(ConceptStore.class);
  private final RbacStore rbac = mock(RbacStore.class);
  private final CurriculumChangeService service =
      new CurriculumChangeService(changes, subjects, concepts, rbac);
  private final Subject subject =
      Subject.create(READER.tenantId(), "Toán", "Lớp 10", null, READER.accountId(), NOW);
  private final Topic chapter =
      Topic.createChapter(subject, "Chương 1", 0, READER.accountId(), NOW);
  private final Topic lesson = Topic.createLesson(chapter, "Bài 1", 0, READER.accountId(), NOW);
  private final Concept concept =
      Concept.create(lesson, "Mệnh đề", null, 0, READER.accountId(), NOW);

  @BeforeEach
  void allowRead() {
    when(rbac.hasEffectivePermission(READER.accountId(), READER.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void readsSubjectHistoryIncludingDeletedNodesEvenWhenTheSubjectIsArchived(boolean archived) {
    when(subjects.findById(READER, subject.id()))
        .thenReturn(Optional.of(archived ? subject.archive(NOW) : subject));
    CurriculumChange deleted = CurriculumChange.deleted(concept, lesson, READER.accountId(), NOW);
    CurriculumChangePage expected = new CurriculumChangePage(List.of(deleted), 2, 20, 41, 3, false);
    when(changes.findBySubject(READER, subject.id(), 2, 20)).thenReturn(expected);

    assertThat(service.subjectChanges(READER, subject.id(), 2, 20)).isSameAs(expected);
    verify(changes).findBySubject(READER, subject.id(), 2, 20);
    verifyNoInteractions(concepts);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void readsActiveAndArchivedConceptHistoryWithTheRequestedPagination(boolean archived) {
    when(concepts.findById(READER, concept.id()))
        .thenReturn(Optional.of(archived ? concept.archive(NOW) : concept));
    CurriculumChangePage expected = new CurriculumChangePage(List.of(), 4, 100, 0, 0, false);
    when(changes.findByNode(READER, concept.id(), 4, 100)).thenReturn(expected);

    assertThat(service.conceptChanges(READER, concept.id(), 4, 100)).isSameAs(expected);
    verify(changes).findByNode(READER, concept.id(), 4, 100);
    verifyNoInteractions(subjects);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void rejectsRevokedReadPermissionBeforeAnyLookupOrPaginationValidation(boolean forConcept) {
    when(rbac.hasEffectivePermission(READER.accountId(), READER.tenantId(), "CONTENT_READ"))
        .thenReturn(false);
    assertThatThrownBy(() -> read(forConcept, READER, -1, 0))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    verifyNoInteractions(subjects, concepts, changes);
  }

  @ParameterizedTest
  @CsvSource({
    "false,-1,20,/page",
    "true,-1,20,/page",
    "false,0,0,/size",
    "true,0,0,/size",
    "false,0,101,/size",
    "true,0,101,/size",
    "false,0,-1,/size",
    "true,0,-1,/size"
  })
  void rejectsInvalidPaginationBeforeAccessingResources(
      boolean forConcept, int page, int size, String field) {
    assertThatThrownBy(() -> read(forConcept, READER, page, size))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            failure -> {
              assertThat(failure.errorCode()).isEqualTo(CurriculumErrorCode.PAGE_INVALID);
              assertThat(failure.errorCode().code()).isEqualTo("CURRICULUM_PAGE_INVALID");
              assertThat(failure.field()).isEqualTo(field);
            });
    verifyNoInteractions(subjects, concepts, changes);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void hidesDeletedOrUnknownResourcesWithoutQueryingTheirRemainingHistory(boolean forConcept) {
    assertThatThrownBy(() -> read(forConcept, READER, 0, 1))
        .isInstanceOf(CurriculumNotFoundException.class);
    verifyNoInteractions(changes);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void looksUpResourcesInTheCurrentWorkspaceBeforeLoadingHistory(boolean forConcept) {
    TenantContext other =
        new TenantContext(UUID.randomUUID(), READER.accountId(), "other-workspace");
    when(rbac.hasEffectivePermission(other.accountId(), other.tenantId(), "CONTENT_READ"))
        .thenReturn(true);
    when(subjects.findById(READER, subject.id())).thenReturn(Optional.of(subject));
    when(concepts.findById(READER, concept.id())).thenReturn(Optional.of(concept));

    assertThatThrownBy(() -> read(forConcept, other, 0, 20))
        .isInstanceOf(CurriculumNotFoundException.class);
    if (forConcept) verify(concepts).findById(other, concept.id());
    else verify(subjects).findById(other, subject.id());
    verifyNoInteractions(changes);
  }

  @ParameterizedTest
  @CsvSource({"false,1", "true,1", "false,100", "true,100"})
  void acceptsPageSizeBoundariesAndPreservesEmptyPageMetadata(boolean forConcept, int size) {
    when(subjects.findById(READER, subject.id())).thenReturn(Optional.of(subject));
    when(concepts.findById(READER, concept.id())).thenReturn(Optional.of(concept));
    CurriculumChangePage expected = new CurriculumChangePage(List.of(), 0, size, 0, 0, false);
    when(changes.findBySubject(READER, subject.id(), 0, size)).thenReturn(expected);
    when(changes.findByNode(READER, concept.id(), 0, size)).thenReturn(expected);
    assertThat(read(forConcept, READER, 0, size)).isSameAs(expected);
  }

  private CurriculumChangePage read(boolean forConcept, TenantContext tenant, int page, int size) {
    return forConcept
        ? service.conceptChanges(tenant, concept.id(), page, size)
        : service.subjectChanges(tenant, subject.id(), page, size);
  }
}
