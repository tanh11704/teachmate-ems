package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.TestcontainersConfiguration;
import com.ems.teachmate.curriculum.application.port.out.SubjectStore;
import com.ems.teachmate.curriculum.domain.exception.CurriculumAccessDeniedException;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.SubjectStatus;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
@SpringBootTest
class SubjectPersistenceTests {
  private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.MICROS);

  @Autowired SubjectStore subjects;

  @Autowired JdbcTemplate jdbc;

  private TenantContext teacher;
  private TenantContext otherTeacher;

  @BeforeEach
  void createTeachers() {
    teacher = newTeacherWorkspace();
    otherTeacher = newTeacherWorkspace();
  }

  @Test
  void storesAndReadsSubjectWithinItsWorkspaceOnly() {
    Subject created = subjects.create(teacher, subject(teacher, "Toán", "Lớp 10", "GDPT 2018"));

    assertThat(subjects.findById(teacher, created.id())).contains(created);
    assertThat(subjects.findById(otherTeacher, created.id())).isEmpty();
    assertThat(subjects.findAll(otherTeacher, null, null, null)).isEmpty();
    assertThatThrownBy(() -> subjects.create(otherTeacher, created))
        .isInstanceOf(CurriculumAccessDeniedException.class);
  }

  @Test
  void savesUpdatesAndArchivedState() {
    Subject created = subjects.create(teacher, subject(teacher, "Toán", "Lớp 10", null));
    Instant later = NOW.plusSeconds(60);

    Subject archived =
        subjects.save(
            teacher, created.update("Đại số", "Lớp 10", "GDPT 2018", later).archive(later));

    assertThat(subjects.findById(teacher, created.id())).contains(archived);
    assertThat(archived.status()).isEqualTo(SubjectStatus.ARCHIVED);
    assertThat(archived.framework()).isEqualTo("GDPT 2018");
  }

  @Test
  void rejectsDuplicateActiveSubjectIgnoringCaseButAllowsReuseAfterArchive() {
    Subject first = subjects.create(teacher, subject(teacher, "Toán", "Lớp 10", "GDPT 2018"));

    assertThatThrownBy(
            () -> subjects.create(teacher, subject(teacher, "toán", "lớp 10", "gdpt 2018")))
        .isInstanceOfSatisfying(
            InvalidCurriculumDataException.class,
            exception -> {
              assertThat(exception.errorCode()).isEqualTo(CurriculumErrorCode.NAME_DUPLICATE);
              assertThat(exception.field()).isEqualTo("/name");
            });
    assertThat(subjects.create(otherTeacher, subject(otherTeacher, "Toán", "Lớp 10", "GDPT 2018")))
        .isNotNull();
    assertThat(subjects.create(teacher, subject(teacher, "Toán", "Lớp 11", "GDPT 2018")))
        .isNotNull();

    subjects.save(teacher, first.archive(NOW));
    assertThat(subjects.create(teacher, subject(teacher, "Toán", "Lớp 10", "GDPT 2018")))
        .isNotNull();
  }

  @Test
  void filtersByNameGradeAndStatusSortedByName() {
    subjects.create(teacher, subject(teacher, "Vật lí", "Lớp 10", null));
    subjects.create(teacher, subject(teacher, "Toán nâng cao", "Lớp 11", null));
    Subject math = subjects.create(teacher, subject(teacher, "Toán", "Lớp 10", null));
    subjects.save(teacher, math.archive(NOW));

    assertThat(names(subjects.findAll(teacher, null, null, null)))
        .containsExactly("Toán", "Toán nâng cao", "Vật lí");
    assertThat(names(subjects.findAll(teacher, "TOÁN", null, null)))
        .containsExactly("Toán", "Toán nâng cao");
    assertThat(names(subjects.findAll(teacher, null, "lớp 10", null)))
        .containsExactly("Toán", "Vật lí");
    assertThat(names(subjects.findAll(teacher, "toán", null, SubjectStatus.ACTIVE)))
        .containsExactly("Toán nâng cao");
  }

  private static Subject subject(
      TenantContext tenant, String name, String gradeLevel, String framework) {
    return Subject.create(tenant.tenantId(), name, gradeLevel, framework, tenant.accountId(), NOW);
  }

  private static List<String> names(List<Subject> found) {
    return found.stream().map(Subject::name).toList();
  }

  private TenantContext newTeacherWorkspace() {
    UUID accountId = UUID.randomUUID();
    UUID workspaceId = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO identity.accounts (id, email, password_hash) VALUES (?, ?, 'test-hash')",
        accountId,
        "curriculum-" + accountId + "@example.test");
    jdbc.update(
        "INSERT INTO organization.workspaces (id, name, type) VALUES (?, 'Không gian cá nhân', 'PERSONAL')",
        workspaceId);
    return new TenantContext(workspaceId, accountId, "curriculum-test");
  }
}
