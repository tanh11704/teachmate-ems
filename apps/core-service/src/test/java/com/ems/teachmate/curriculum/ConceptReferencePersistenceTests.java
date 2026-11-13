package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.curriculum.application.port.out.ConceptReferenceStore;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.ConceptReference;
import com.ems.teachmate.curriculum.application.query.ConceptReferenceSource;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.PlatformWorkspace;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

@Transactional
class ConceptReferencePersistenceTests extends CurriculumPersistenceTestSupport {
  @Autowired ConceptReferenceStore references;
  @Autowired SubjectStore subjects;
  @Autowired TopicStore topics;
  @Autowired ConceptStore concepts;

  private TenantContext teacher;
  private TenantContext platform;
  private Topic lesson;
  private Topic platformLesson;

  @BeforeEach
  void createTrees() {
    teacher = newTeacherWorkspace();
    platform = new TenantContext(PlatformWorkspace.ID, PlatformWorkspace.SYSTEM_ACCOUNT_ID, "test");
    lesson = tree(teacher);
    platformLesson = tree(platform);
  }

  @Test
  void workspaceReturnsCurrentLabelsAndOnlyActiveConceptsAreSelectable() {
    Concept active = concept(teacher, lesson, "Active");
    Concept archived = concepts.save(teacher, concept(teacher, lesson, "Archived").archive(NOW));
    List<UUID> ids = List.of(active.id(), archived.id(), UUID.randomUUID());

    assertThat(references.lockSelectableInWorkspace(teacher, ids))
        .containsExactly(reference(active, ConceptReferenceSource.WORKSPACE, true));
    assertThat(references.workspaceLabels(teacher, ids))
        .containsExactlyInAnyOrder(
            reference(active, ConceptReferenceSource.WORKSPACE, true),
            reference(archived, ConceptReferenceSource.WORKSPACE, false));
    jdbc.update("UPDATE curriculum.concepts SET name = 'Renamed' WHERE id = ?", active.id());
    assertThat(references.workspaceLabels(teacher, List.of(active.id())))
        .extracting(ConceptReference::name)
        .containsExactly("Renamed");
  }

  @Test
  void archivedSubjectPreventsSelectionButRetainsLabels() {
    Concept active = concept(teacher, lesson, "Active");
    jdbc.update(
        "UPDATE curriculum.subjects SET status = 'ARCHIVED' WHERE id = ?", lesson.subjectId());

    assertThat(references.lockSelectableInWorkspace(teacher, List.of(active.id()))).isEmpty();
    assertThat(references.workspaceLabels(teacher, List.of(active.id())))
        .containsExactly(reference(active, ConceptReferenceSource.WORKSPACE, false));
  }

  @Test
  void otherWorkspaceAndPlatformDraftNeverLeakThroughWorkspaceLookup() {
    Concept own = concept(teacher, lesson, "Own");
    Concept draft = concept(platform, platformLesson, "Draft");
    TenantContext other = newTeacherWorkspace();

    assertThat(references.lockSelectableInWorkspace(other, List.of(own.id(), draft.id())))
        .isEmpty();
    assertThat(references.lockSelectableInWorkspace(teacher, List.of(draft.id()))).isEmpty();
    assertThat(references.lockSelectableInWorkspace(platform, List.of(draft.id()))).isEmpty();
    assertThat(references.selectablePlatform(List.of(draft.id()))).isEmpty();
    assertThat(references.workspaceLabels(other, List.of(own.id(), draft.id()))).isEmpty();
    assertThat(references.workspaceLabels(teacher, List.of(draft.id()))).isEmpty();
    assertThat(references.workspaceLabels(platform, List.of(draft.id()))).isEmpty();
    assertThat(references.platformLabels(List.of(draft.id()))).isEmpty();
  }

  @Test
  void latestPublishedLabelsIgnoreUnpublishedRenamesAlongTheEntirePath() {
    Concept published = concept(platform, platformLesson, "Published");
    publish(published, "ACTIVE");
    ConceptReference expected = reference(published, ConceptReferenceSource.PLATFORM, true);
    jdbc.update(
        "UPDATE curriculum.concepts SET name = 'Draft concept' WHERE id = ?", published.id());
    jdbc.update(
        "UPDATE curriculum.topics SET name = 'Draft lesson' WHERE id = ?", platformLesson.id());
    jdbc.update(
        "UPDATE curriculum.topics SET name = 'Draft chapter' WHERE id = ?",
        platformLesson.parentId());
    jdbc.update(
        "UPDATE curriculum.subjects SET name = 'Draft subject' WHERE id = ?",
        platformLesson.subjectId());

    assertThat(references.selectablePlatform(List.of(published.id()))).containsExactly(expected);
    assertThat(references.platformLabels(List.of(published.id()))).containsExactly(expected);
  }

  @Test
  void archivedInLatestReleaseRetainsLabelsButCannotBeSelected() {
    Concept published = concept(platform, platformLesson, "Published");
    publish(published, "ACTIVE");
    publish(published, "ARCHIVED");

    assertThat(references.selectablePlatform(List.of(published.id()))).isEmpty();
    assertThat(references.platformLabels(List.of(published.id())))
        .containsExactly(reference(published, ConceptReferenceSource.PLATFORM, false));
  }

  @Test
  void missingFromLatestReleaseUsesLastContainingReleaseForLabelsOnly() {
    Concept old = concept(platform, platformLesson, "Old");
    Concept current = concept(platform, platformLesson, "Current");
    publish(old, "ACTIVE");
    publish(current, "ACTIVE");

    assertThat(references.selectablePlatform(List.of(old.id(), current.id())))
        .containsExactly(reference(current, ConceptReferenceSource.PLATFORM, true));
    assertThat(references.platformLabels(List.of(old.id())))
        .containsExactly(reference(old, ConceptReferenceSource.PLATFORM, false));
  }

  @Test
  void deletedDraftConceptCannotBeSelectedEvenIfLatestReleaseContainsIt() {
    Concept published = concept(platform, platformLesson, "Published");
    publish(published, "ACTIVE");
    concepts.delete(platform, published);

    assertThat(references.selectablePlatform(List.of(published.id()))).isEmpty();
    assertThat(references.platformLabels(List.of(published.id())))
        .containsExactly(reference(published, ConceptReferenceSource.PLATFORM, false));
  }

  @Test
  void emptySetsReturnNoReferences() {
    assertThat(references.lockSelectableInWorkspace(teacher, List.of())).isEmpty();
    assertThat(references.selectablePlatform(List.of())).isEmpty();
    assertThat(references.workspaceLabels(teacher, List.of())).isEmpty();
    assertThat(references.platformLabels(List.of())).isEmpty();
  }

  private Topic tree(TenantContext tenant) {
    Subject subject =
        subjects.create(
            tenant,
            Subject.create(
                tenant.tenantId(),
                "Subject " + UUID.randomUUID(),
                "12",
                null,
                tenant.accountId(),
                NOW));
    Topic chapter =
        topics.create(tenant, Topic.createChapter(subject, "Chapter", 0, tenant.accountId(), NOW));
    return topics.create(tenant, Topic.createLesson(chapter, "Lesson", 0, tenant.accountId(), NOW));
  }

  private Concept concept(TenantContext tenant, Topic target, String name) {
    return concepts.create(tenant, Concept.create(target, name, null, 0, tenant.accountId(), NOW));
  }

  private ConceptReference reference(
      Concept concept, ConceptReferenceSource source, boolean selectable) {
    return new ConceptReference(
        concept.id(),
        concept.name(),
        jdbc.queryForObject(
            "SELECT name FROM curriculum.subjects WHERE id = ?", String.class, concept.subjectId()),
        "Chapter",
        "Lesson",
        source,
        selectable);
  }

  private void publish(Concept concept, String status) {
    UUID releaseId = UUID.randomUUID();
    int version =
        jdbc.queryForObject(
            "SELECT coalesce(max(version), 0) + 1 FROM curriculum.taxonomy_releases",
            Integer.class);
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_releases (id, version, note, published_by, published_at)
        VALUES (?, ?, 'Test', ?, ?)
        """,
        releaseId,
        version,
        platform.accountId(),
        Timestamp.from(NOW));
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_release_nodes
          (release_id, node_id, node_type, subject_id, parent_id, name, status, sort_order)
        SELECT ?, id, 'SUBJECT', id, NULL, name, status, 0
        FROM curriculum.subjects WHERE id = ?
        """,
        releaseId,
        concept.subjectId());
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_release_nodes
          (release_id, node_id, node_type, subject_id, parent_id, name, status, sort_order)
        SELECT ?, id, kind, subject_id, parent_id, name, 'ACTIVE', sort_order
        FROM curriculum.topics WHERE subject_id = ?
        """,
        releaseId,
        concept.subjectId());
    jdbc.update(
        """
        INSERT INTO curriculum.taxonomy_release_nodes
          (release_id, node_id, node_type, subject_id, parent_id, name, status, sort_order)
        VALUES (?, ?, 'CONCEPT', ?, ?, ?, ?, 0)
        """,
        releaseId,
        concept.id(),
        concept.subjectId(),
        concept.topicId(),
        concept.name(),
        status);
  }
}
