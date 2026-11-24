package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.application.query.CurriculumChangePage;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumChangeEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.CurriculumChangeMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaCurriculumChangeRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class CurriculumChangePersistenceTests extends CurriculumPersistenceTestSupport {
  @Autowired SubjectStore subjects;
  @Autowired JpaCurriculumChangeRepository changes;
  @Autowired CurriculumChangeMapper mapper;
  @Autowired CurriculumChangeStore store;
  private TenantContext teacher;
  private Subject subject;

  @BeforeEach
  void createSubject() {
    teacher = newTeacherWorkspace();
    subject =
        subjects.create(
            teacher,
            Subject.create(teacher.tenantId(), "Toán", "Lớp 10", null, teacher.accountId(), NOW));
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void roundTripsRelatedNodeSnapshots(boolean added) {
    Topic chapter = Topic.createChapter(subject, "Chương", 0, teacher.accountId(), NOW);
    Topic lesson = Topic.createLesson(chapter, "Bài", 0, teacher.accountId(), NOW);
    Concept concept = Concept.create(lesson, "B", null, 0, teacher.accountId(), NOW);
    Concept prerequisite = Concept.create(lesson, "A", null, 1, teacher.accountId(), NOW);
    CurriculumChange change =
        added
            ? CurriculumChange.prerequisiteAdded(concept, prerequisite, teacher.accountId(), NOW)
            : CurriculumChange.prerequisiteRemoved(concept, prerequisite, teacher.accountId(), NOW);
    store.append(teacher, List.of(change));
    assertThat(store.findByNode(teacher, concept.id(), 0, 20).items()).containsExactly(change);
  }

  @Test
  void roundTripsAllColumnsWithoutRequiringTheNodeOrParentsToStillExist() {
    Topic chapter = Topic.createChapter(subject, "Chương 1", 0, teacher.accountId(), NOW);
    Topic oldLesson = Topic.createLesson(chapter, "Bài 1", 0, teacher.accountId(), NOW);
    Topic newLesson = Topic.createLesson(chapter, "Bài 2", 1, teacher.accountId(), NOW);
    Concept before = Concept.create(oldLesson, "Mệnh đề", null, 0, teacher.accountId(), NOW);
    Concept after = before.update("Tên mới", null, NOW).moveTo(newLesson, 0, NOW);
    CurriculumChange change =
        CurriculumChange.moved(before, after, oldLesson, newLesson, teacher.accountId(), NOW);
    changes.saveAndFlush(mapper.toEntity(change));

    assertThat(
            changes
                .findByWorkspaceIdAndSubjectIdOrderByOccurredAtDescIdDesc(
                    teacher.tenantId(), subject.id(), PageRequest.of(0, 20))
                .map(mapper::toDomain))
        .containsExactly(change);
    assertThat(
            changes
                .findByWorkspaceIdAndNodeIdOrderByOccurredAtDescIdDesc(
                    teacher.tenantId(), before.id(), PageRequest.of(0, 20))
                .map(mapper::toDomain))
        .containsExactly(change);
    assertThat(
            changes.findByWorkspaceIdAndNodeIdOrderByOccurredAtDescIdDesc(
                teacher.tenantId(), subject.id(), PageRequest.of(0, 20)))
        .isEmpty();
  }

  @Test
  void ordersAndPaginatesByTimeThenIdWhileFilteringBothQueriesByWorkspace() {
    persist(new UUID(0, 1), NOW);
    persist(new UUID(0, 2), NOW);
    persist(new UUID(0, 3), NOW.plusSeconds(1));
    Page<CurriculumChangeEntity> first =
        changes.findByWorkspaceIdAndSubjectIdOrderByOccurredAtDescIdDesc(
            teacher.tenantId(), subject.id(), PageRequest.of(0, 2));
    assertThat(first)
        .extracting(CurriculumChangeEntity::getId)
        .containsExactly(new UUID(0, 3), new UUID(0, 2));
    assertThat(first.getTotalElements()).isEqualTo(3);
    assertThat(first.getTotalPages()).isEqualTo(2);
    assertThat(first.hasNext()).isTrue();
    Page<CurriculumChangeEntity> second =
        changes.findByWorkspaceIdAndNodeIdOrderByOccurredAtDescIdDesc(
            teacher.tenantId(), subject.id(), PageRequest.of(1, 2));
    assertThat(second).extracting(CurriculumChangeEntity::getId).containsExactly(new UUID(0, 1));
    assertThat(second.hasNext()).isFalse();
    UUID otherWorkspace = newTeacherWorkspace().tenantId();
    assertThat(
            changes.findByWorkspaceIdAndSubjectIdOrderByOccurredAtDescIdDesc(
                otherWorkspace, subject.id(), PageRequest.of(0, 2)))
        .isEmpty();
    assertThat(
            changes.findByWorkspaceIdAndNodeIdOrderByOccurredAtDescIdDesc(
                otherWorkspace, subject.id(), PageRequest.of(0, 2)))
        .isEmpty();
  }

  @Test
  void databaseRejectsUpdatingAnExistingChange() {
    CurriculumChangeEntity change = persist(UUID.randomUUID(), NOW);
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "UPDATE curriculum.change_log SET name_after = ? WHERE id = ? AND workspace_id = ?",
                    "Tampered label",
                    change.getId(),
                    teacher.tenantId()))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("append-only");
    assertThat(
            changes.findByWorkspaceIdAndSubjectIdOrderByOccurredAtDescIdDesc(
                teacher.tenantId(), subject.id(), PageRequest.of(0, 20)))
        .extracting(CurriculumChangeEntity::getNameAfter)
        .containsExactly("Toán");
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void deletingTheSubjectOrWorkspaceCascadesItsHistory(boolean workspace) {
    persist(UUID.randomUUID(), NOW);
    if (workspace) {
      jdbc.update("DELETE FROM organization.workspaces WHERE id = ?", teacher.tenantId());
    } else {
      jdbc.update(
          "DELETE FROM curriculum.subjects WHERE id = ? AND workspace_id = ?",
          subject.id(),
          teacher.tenantId());
    }
    assertThat(
            changes.findByWorkspaceIdAndSubjectIdOrderByOccurredAtDescIdDesc(
                teacher.tenantId(), subject.id(), PageRequest.of(0, 20)))
        .isEmpty();
  }

  @Test
  void storeAppendsAndPagesDomainChangesWithoutExposingOtherWorkspaces() {
    Topic chapter = Topic.createChapter(subject, "Chương 1", 0, teacher.accountId(), NOW);
    Topic renamed = chapter.rename("Chương mới", NOW);
    List<CurriculumChange> history =
        List.of(
            CurriculumChange.created(chapter, null, teacher.accountId(), NOW),
            CurriculumChange.renamed(chapter, renamed, teacher.accountId(), NOW.plusSeconds(1)),
            CurriculumChange.deleted(renamed, null, teacher.accountId(), NOW.plusSeconds(2)));
    store.append(teacher, history);

    CurriculumChangePage first = store.findBySubject(teacher, subject.id(), 0, 2);
    assertThat(first.items()).containsExactly(history.get(2), history.get(1));
    assertThat(first.page()).isZero();
    assertThat(first.size()).isEqualTo(2);
    assertThat(first.totalItems()).isEqualTo(3);
    assertThat(first.totalPages()).isEqualTo(2);
    assertThat(first.hasNext()).isTrue();
    assertThatThrownBy(() -> first.items().clear())
        .isInstanceOf(UnsupportedOperationException.class);
    CurriculumChangePage second = store.findByNode(teacher, chapter.id(), 1, 2);
    assertThat(second.items()).containsExactly(history.getFirst());
    assertThat(second.page()).isEqualTo(1);
    assertThat(second.totalItems()).isEqualTo(3);
    assertThat(second.hasNext()).isFalse();
    CurriculumChangePage beyondLast = store.findBySubject(teacher, subject.id(), 4, 2);
    assertThat(beyondLast.items()).isEmpty();
    assertThat(beyondLast.page()).isEqualTo(4);
    assertThat(beyondLast.totalItems()).isEqualTo(3);
    assertThat(beyondLast.hasNext()).isFalse();
    TenantContext other = newTeacherWorkspace();
    CurriculumChangePage hidden = store.findBySubject(other, subject.id(), 0, 2);
    assertThat(hidden.items()).isEmpty();
    assertThat(hidden.totalItems()).isZero();
    assertThat(hidden.totalPages()).isZero();
    assertThat(hidden.hasNext()).isFalse();
    assertThat(store.findByNode(other, chapter.id(), 0, 2).items()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void rejectsAnEntireMixedWorkspaceBatchRegardlessOfItsOrder(boolean foreignFirst) {
    TenantContext other = newTeacherWorkspace();
    Subject foreignSubject =
        Subject.create(other.tenantId(), "Vật lí", "Lớp 10", null, other.accountId(), NOW);
    CurriculumChange owned = CurriculumChange.created(subject, teacher.accountId(), NOW);
    CurriculumChange foreign = CurriculumChange.created(foreignSubject, other.accountId(), NOW);

    assertThatThrownBy(
            () ->
                store.append(
                    teacher, foreignFirst ? List.of(foreign, owned) : List.of(owned, foreign)))
        .isInstanceOf(CurriculumAccessDeniedException.class);
    assertThat(store.findBySubject(teacher, subject.id(), 0, 20).items()).isEmpty();
    assertThat(store.findBySubject(other, foreignSubject.id(), 0, 20).items()).isEmpty();
  }

  @Test
  void rollsBackTheWholeAppendWhenOneChangeViolatesAForeignKey() {
    Subject missing =
        Subject.create(teacher.tenantId(), "Chưa lưu", "Lớp 10", null, teacher.accountId(), NOW);
    List<CurriculumChange> batch =
        List.of(
            CurriculumChange.created(subject, teacher.accountId(), NOW),
            CurriculumChange.created(missing, teacher.accountId(), NOW));

    assertThatThrownBy(() -> store.append(teacher, batch))
        .isInstanceOf(DataIntegrityViolationException.class);
    assertThat(store.findBySubject(teacher, subject.id(), 0, 20).items()).isEmpty();
  }

  @Test
  void appendingWithAnExistingIdCannotRewriteHistory() {
    CurriculumChange original = CurriculumChange.created(subject, teacher.accountId(), NOW);
    store.append(teacher, List.of(original));
    CurriculumChangeEntity tampered = mapper.toEntity(original);
    tampered.setNameAfter("Tampered label");

    assertThatThrownBy(() -> store.append(teacher, List.of(mapper.toDomain(tampered))))
        .isInstanceOf(DataAccessException.class)
        .hasMessageContaining("append-only");
    assertThat(store.findBySubject(teacher, subject.id(), 0, 20).items()).containsExactly(original);
  }

  private CurriculumChangeEntity persist(UUID id, Instant occurredAt) {
    CurriculumChangeEntity entity =
        mapper.toEntity(CurriculumChange.created(subject, teacher.accountId(), occurredAt));
    entity.setId(id);
    return changes.saveAndFlush(entity);
  }
}
