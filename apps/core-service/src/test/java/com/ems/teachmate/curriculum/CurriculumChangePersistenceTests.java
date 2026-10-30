package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.entity.CurriculumChangeEntity;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.mapper.CurriculumChangeMapper;
import com.ems.teachmate.curriculum.infrastructure.persistence.jpa.repository.JpaCurriculumChangeRepository;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class CurriculumChangePersistenceTests extends CurriculumPersistenceTestSupport {
  @Autowired SubjectStore subjects;
  @Autowired JpaCurriculumChangeRepository changes;
  @Autowired CurriculumChangeMapper mapper;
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

  private CurriculumChangeEntity persist(UUID id, Instant occurredAt) {
    CurriculumChangeEntity entity =
        mapper.toEntity(CurriculumChange.created(subject, teacher.accountId(), occurredAt));
    entity.setId(id);
    return changes.saveAndFlush(entity);
  }
}
