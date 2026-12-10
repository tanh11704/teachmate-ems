package com.ems.teachmate.assessment.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.in.PublishAssessment;
import com.ems.teachmate.assessment.application.port.out.*;
import com.ems.teachmate.assessment.application.query.*;
import com.ems.teachmate.assessment.domain.exception.*;
import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;

class AssessmentPublicationServiceTests {
  final TenantContext tenant =
      new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "publication-test");
  final UUID id = UUID.randomUUID(), publicationId = UUID.randomUUID();
  final Instant now = Instant.parse("2026-11-16T01:00:00.123456789Z");
  final AssessmentReader reader = mock(AssessmentReader.class);
  final AssessmentWriter writer = mock(AssessmentWriter.class);
  final AssessmentItemStore items = mock(AssessmentItemStore.class);
  final AssessmentBlueprintStore blueprints = mock(AssessmentBlueprintStore.class);
  final BlueprintGenerationStore generations = mock(BlueprintGenerationStore.class);
  final QuestionCatalog catalog = mock(QuestionCatalog.class);
  final QuestionPublisher questions = mock(QuestionPublisher.class);
  final AttemptActivity attempts = mock(AttemptActivity.class);
  final WorkspacePermissions permissions = mock(WorkspacePermissions.class);
  final AssessmentPublishedEvents events = mock(AssessmentPublishedEvents.class);
  final MemoryStore publications = new MemoryStore();
  final AssessmentPublicationService service =
      new AssessmentPublicationService(
          reader,
          writer,
          items,
          blueprints,
          generations,
          catalog,
          publications,
          questions,
          attempts,
          new AssessmentAuthorization(permissions),
          events,
          Clock.fixed(now, ZoneOffset.UTC));
  final AssessmentPolicy policy =
      new AssessmentPolicy(
          3600,
          1,
          AssessmentPolicy.FeedbackReleaseMode.AFTER_WINDOW_CLOSE,
          AssessmentPolicy.FeedbackDetailLevel.SCORE_ONLY,
          false,
          false,
          now.minusSeconds(60),
          now.plusSeconds(7200),
          0,
          RepetitionPolicy.allowRepeat());
  final Assessment assessment =
      Assessment.draft(
          id, tenant.tenantId(), "Đề", AssessmentType.QUIZ, policy, tenant.accountId(), now);
  final List<AssessmentItem> selected =
      List.of(
          new AssessmentItem(UUID.randomUUID(), 2, BigDecimal.ONE),
          new AssessmentItem(UUID.randomUUID(), 3, BigDecimal.TEN));

  @BeforeEach
  void setup() {
    when(permissions.has(eq(tenant), anyString())).thenReturn(true);
    when(writer.findForUpdate(tenant, id)).thenReturn(Optional.of(assessment));
    when(reader.find(tenant, id)).thenReturn(Optional.of(assessment));
    when(items.find(tenant, id))
        .thenReturn(Optional.of(new AssessmentComposition(id, tenant.tenantId(), 1, selected)));
    when(catalog.resolve(eq(tenant), anyList(), anySet()))
        .thenReturn(
            selected.stream()
                .map(
                    i ->
                        new CatalogQuestion(
                            i.questionId(),
                            i.questionVersion(),
                            i.questionVersion(),
                            CatalogQuestion.Eligibility.ELIGIBLE,
                            null))
                .toList());
  }

  @Test
  void createPinsInOrderAndEmitsOnlyOnceAcrossBothReplayKeys() {
    PublishAssessment.Result created = service.publish(tenant, id, publicationId, 1, 1);
    assertThat(created.created()).isTrue();
    assertThat(created.publication().publishedAt().getNano()).isEqualTo(123456000);
    org.mockito.InOrder order = inOrder(questions);
    for (AssessmentItem i : selected)
      order.verify(questions).pin(tenant, publicationId, i.questionId(), i.questionVersion());
    assertThat(service.publish(tenant, id, publicationId, 1, 1).created()).isFalse();
    assertThat(service.publish(tenant, id, UUID.randomUUID(), 1, 1).publication())
        .isEqualTo(created.publication());
    verify(events, times(1)).publish(tenant, created.publication());
    assertThat(publications.marked).isEqualTo(1);
  }

  @Test
  void conflictingUuidAndStaleVersionsNeverWrite() {
    service.publish(tenant, id, publicationId, 1, 1);
    assertCode(
        () -> service.publish(tenant, id, publicationId, 2, 1),
        AssessmentPolicyError.ASSESSMENT_PUBLICATION_CONFLICT);
    assertCode(
        () -> service.publish(tenant, id, UUID.randomUUID(), 2, 1),
        AssessmentPolicyError.POLICY_VERSION_CONFLICT);
    assertCode(
        () -> service.publish(tenant, id, UUID.randomUUID(), 1, 2),
        AssessmentPolicyError.ASSESSMENT_ITEMS_VERSION_CONFLICT);
    assertThat(publications.rows).hasSize(1);
  }

  @Test
  void blockersAbortBeforeSavingPinningOrEvents() {
    when(catalog.resolve(eq(tenant), anyList(), anySet()))
        .thenReturn(
            List.of(
                new CatalogQuestion(
                    selected.getFirst().questionId(),
                    2,
                    2,
                    CatalogQuestion.Eligibility.NOT_READY,
                    null)));
    assertThatThrownBy(() -> service.publish(tenant, id, publicationId, 1, 1))
        .isInstanceOf(AssessmentNotPublishableException.class);
    assertThat(publications.rows).isEmpty();
    verifyNoInteractions(questions, events);
  }

  @Test
  void everyPublishPermissionIsRequiredEvenForReplay() {
    for (String permission : List.of("ASSESSMENT_MANAGE", "CONTENT_READ", "CONTENT_AUTHOR")) {
      when(permissions.has(tenant, permission)).thenReturn(false);
      assertCode(
          () -> service.publish(tenant, id, publicationId, 1, 1),
          AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED);
      when(permissions.has(tenant, permission)).thenReturn(true);
    }
    verifyNoInteractions(questions, events);
  }

  @Test
  void newPolicyVersionCreatesRevisionTwoWithDistinctPinKey() {
    AssessmentPublication first = service.publish(tenant, id, publicationId, 1, 1).publication();
    Assessment revised =
        assessment
            .revise("Đề mới", AssessmentType.QUIZ, 1, policy, tenant.accountId(), now)
            .assessment();
    when(writer.findForUpdate(tenant, id)).thenReturn(Optional.of(revised));
    UUID next = UUID.randomUUID();
    AssessmentPublication second = service.publish(tenant, id, next, 2, 1).publication();
    assertThat(second.revisionNumber()).isEqualTo(2);
    assertThat(first.title()).isEqualTo("Đề");
    assertThat(first.policySnapshot().version()).isEqualTo(1);
    verify(questions).pin(tenant, next, selected.getFirst().questionId(), 2);
  }

  @Test
  void reviewerWithoutContentGetsUnavailableItemsWithoutCallingQuestionbank() {
    when(permissions.has(tenant, "CONTENT_READ")).thenReturn(false);
    assertThat(service.readiness(tenant, id).blockers())
        .allMatch(b -> b.code() == PublicationBlocker.Code.ITEM_NOT_FOUND);
    verifyNoInteractions(catalog);
  }

  void assertCode(Runnable action, AssessmentPolicyError error) {
    assertThatThrownBy(action::run)
        .isInstanceOfSatisfying(
            AssessmentPolicyException.class, e -> assertThat(e.error()).isEqualTo(error));
  }

  static class MemoryStore implements AssessmentPublicationStore {
    final Map<UUID, AssessmentPublication> rows = new LinkedHashMap<>();
    int marked;

    public void lockId(UUID id) {}

    public Optional<AssessmentPublication> find(TenantContext t, UUID id) {
      return find(t.tenantId(), id);
    }

    public Optional<AssessmentPublication> find(UUID workspaceId, UUID id) {
      return Optional.ofNullable(rows.get(id)).filter(p -> p.workspaceId().equals(workspaceId));
    }

    public boolean lockAssessmentForStart(UUID workspaceId, UUID assessmentId) {
      throw new AssertionError("Starting attempts is outside this publication fixture");
    }

    public Optional<AssessmentPublication> findByVersions(
        TenantContext t, UUID id, int policy, int items) {
      return rows.values().stream()
          .filter(p -> p.workspaceId().equals(t.tenantId()) && p.matchesRequest(id, policy, items))
          .findFirst();
    }

    public Optional<AssessmentPublication> latest(TenantContext t, UUID id) {
      return rows.values().stream()
          .filter(p -> p.workspaceId().equals(t.tenantId()) && p.assessmentId().equals(id))
          .max(Comparator.comparingInt(AssessmentPublication::revisionNumber));
    }

    public boolean existsElsewhere(UUID id, UUID workspace) {
      return rows.containsKey(id) && !rows.get(id).workspaceId().equals(workspace);
    }

    public void save(TenantContext t, AssessmentPublication p) {
      rows.put(p.id(), p);
    }

    public void markPublished(TenantContext t, UUID id) {
      marked++;
    }
  }
}
