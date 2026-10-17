package com.ems.teachmate.assessment;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ems.teachmate.assessment.application.port.out.DiagnosticStore;
import com.ems.teachmate.assessment.application.service.DiagnosticService;
import com.ems.teachmate.assessment.domain.*;
import com.ems.teachmate.classroom.application.port.in.ClassroomAssessmentAccess;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.identity.domain.model.*;
import com.ems.teachmate.questionbank.application.port.in.QuestionMetadataUseCase;
import com.ems.teachmate.questionbank.application.query.*;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import java.util.stream.*;
import org.junit.jupiter.api.*;

class DiagnosticServiceTests {
  final ClassroomAssessmentAccess classrooms = mock(ClassroomAssessmentAccess.class);
  final DiagnosticStore store = mock(DiagnosticStore.class);
  final RbacStore rbac = mock(RbacStore.class);
  final AccountStore accounts = mock(AccountStore.class);
  final QuestionMetadataUseCase questions = mock(QuestionMetadataUseCase.class);
  final DiagnosticService service =
      new DiagnosticService(store, classrooms, rbac, accounts, questions);
  final UUID classroomId = UUID.randomUUID();
  final UUID workspace = UUID.randomUUID(),
      teacher = UUID.randomUUID(),
      student = UUID.randomUUID();
  final TenantContext tenant = new TenantContext(workspace, teacher, "test");

  @BeforeEach
  void setup() {
    when(rbac.hasEffectivePermission(teacher, workspace, "ASSESSMENT_MANAGE")).thenReturn(true);
    when(rbac.hasEffectivePermission(teacher, workspace, "CONTENT_READ")).thenReturn(true);
    when(classrooms.enrollmentAvailable()).thenReturn(true);
    when(classrooms.managedClassrooms(tenant))
        .thenReturn(
            List.of(
                new ClassroomView(
                    classroomId,
                    workspace,
                    "Lớp Toán",
                    "Toán",
                    null,
                    "ABCD1234",
                    "ACTIVE",
                    Instant.now(),
                    Instant.now())));
    when(classrooms.canManage(tenant, classroomId)).thenReturn(true);
    when(classrooms.hasActiveEnrollment(any(), eq(classroomId), eq(student))).thenReturn(true);
    when(rbac.hasEffectivePermission(student, workspace, "ASSESSMENT_TAKE")).thenReturn(true);
    when(accounts.findByEmail("student@example.test"))
        .thenReturn(
            Optional.of(
                new Account(
                    student,
                    "student@example.test",
                    null,
                    null,
                    null,
                    AccountStatus.ACTIVE,
                    Instant.now(),
                    Instant.now())));
    when(store.findForUpdate(eq(workspace), any())).thenReturn(Optional.empty());
    when(store.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
  }

  private QuestionView question(int number) {
    return new QuestionView(
        new UUID(0, number),
        workspace,
        teacher,
        "teacher@example.test",
        "Câu " + number,
        QuestionType.MULTIPLE_CHOICE,
        List.of(new AnswerItem("A", "Đúng", true), new AnswerItem("B", "Sai", false)),
        null,
        null,
        null,
        "Toán",
        30,
        CognitiveLevel.NHAN_BIET,
        QuestionLifecycle.READY,
        QuestionQuality.INSUFFICIENT_DATA,
        QuestionExposure.UNUSED,
        QuestionVisibility.PRIVATE,
        null,
        null,
        null,
        null,
        null,
        null,
        1,
        List.of("Hàm số"),
        null,
        Instant.now(),
        Instant.now());
  }

  private void bank(int count) {
    IntStream.rangeClosed(1, count)
        .forEach(n -> when(questions.get(tenant, new UUID(0, n))).thenReturn(question(n)));
  }

  private Diagnostic start() {
    return service.start(
        tenant,
        classroomId,
        "student@example.test",
        "Toán",
        List.of("Hàm số"),
        true,
        List.of(new UUID(0, 1)),
        UUID.randomUUID());
  }

  @Test
  void missingEnrollmentIntegrationIsExplicitAndDoesNotCreateOrReadQuestions() {
    when(classrooms.enrollmentAvailable()).thenReturn(false);
    assertThatThrownBy(this::start)
        .isInstanceOf(DiagnosticException.class)
        .extracting("code")
        .isEqualTo("ENROLLMENT_INTEGRATION_PENDING");
    verifyNoInteractions(questions, store);
    assertThat(service.context(tenant).assignmentAvailable()).isFalse();
  }

  @Test
  void teacherChoosesQuestionCountWithoutInventedEvidenceThreshold() {
    bank(1);
    Diagnostic diagnostic = start();
    assertThat(diagnostic.items()).hasSize(1);
    assertThat(diagnostic.items()).allMatch(i -> i.correctKey().equals("A"));
    assertThat(diagnostic.classroomId()).isEqualTo(classroomId);
    assertThat(diagnostic.scopeConfirmedBy()).isEqualTo(teacher);
    assertThat(diagnostic.scopeConfirmedAt()).isEqualTo(diagnostic.createdAt());
    assertThat(diagnostic.evidence().getFirst().samples()).isZero();
  }

  @Test
  void emptyQuestionsOrUnconfirmedScopeNeverSaveADiagnostic() {
    for (boolean confirmed : List.of(false, true)) {
      assertThatThrownBy(
              () ->
                  service.start(
                      tenant,
                      classroomId,
                      "student@example.test",
                      "Toán",
                      List.of("Hàm số"),
                      confirmed,
                      List.of(),
                      UUID.randomUUID()))
          .isInstanceOf(DiagnosticException.class)
          .extracting("code")
          .isEqualTo("INVALID_DIAGNOSTIC_SCOPE");
    }
    assertThatThrownBy(
            () ->
                service.start(
                    tenant,
                    classroomId,
                    "student@example.test",
                    "Toán",
                    List.of("Hàm số"),
                    false,
                    List.of(new UUID(0, 1)),
                    UUID.randomUUID()))
        .isInstanceOf(DiagnosticException.class);
    verify(store, never()).save(any());
    verifyNoInteractions(questions);
  }

  @Test
  void missingEnrollmentOrClassManagementCannotBeReplacedByWorkspacePermission() {
    when(classrooms.hasActiveEnrollment(tenant, classroomId, student)).thenReturn(false);
    assertThatThrownBy(this::start)
        .isInstanceOf(DiagnosticException.class)
        .extracting("code")
        .isEqualTo("DIAGNOSTIC_NOT_FOUND");
    when(classrooms.canManage(tenant, classroomId)).thenReturn(false);
    assertThatThrownBy(this::start)
        .isInstanceOf(DiagnosticException.class)
        .extracting("code")
        .isEqualTo("DIAGNOSTIC_NOT_FOUND");
    verifyNoInteractions(questions);
    verify(store, never()).save(any());
  }

  @Test
  void unrelatedQuestionsCannotBeUsedToAssertTaughtConceptCoverage() {
    bank(1);
    assertThatThrownBy(
            () ->
                service.start(
                    tenant,
                    classroomId,
                    "student@example.test",
                    "Toán",
                    List.of("Phương trình"),
                    true,
                    List.of(new UUID(0, 1)),
                    UUID.randomUUID()))
        .isInstanceOf(DiagnosticException.class)
        .extracting("code")
        .isEqualTo("INVALID_DIAGNOSTIC_SCOPE");
    verify(store, never()).save(any());
  }

  @Test
  void teacherListIsRestrictedToClassesTheyManage() {
    bank(1);
    Diagnostic diagnostic = start();
    when(store.findAll(workspace, null)).thenReturn(List.of(diagnostic));
    when(classrooms.canManage(tenant, classroomId)).thenReturn(false);
    assertThat(service.list(tenant)).isEmpty();
  }

  @Test
  void foreignTenantAndForeignStudentCannotSubmit() {
    bank(6);
    Diagnostic diagnostic = start();
    UUID otherWorkspace = UUID.randomUUID();
    when(rbac.hasEffectivePermission(student, otherWorkspace, "ASSESSMENT_TAKE")).thenReturn(true);
    assertThatThrownBy(
            () ->
                service.submit(
                    new TenantContext(otherWorkspace, student, "test"), diagnostic.id(), Map.of()))
        .isInstanceOf(DiagnosticException.class);
    UUID otherStudent = UUID.randomUUID();
    when(rbac.hasEffectivePermission(otherStudent, workspace, "ASSESSMENT_TAKE")).thenReturn(true);
    when(store.findForUpdate(workspace, diagnostic.id())).thenReturn(Optional.of(diagnostic));
    assertThatThrownBy(
            () ->
                service.submit(
                    new TenantContext(workspace, otherStudent, "test"), diagnostic.id(), Map.of()))
        .isInstanceOf(DiagnosticException.class)
        .extracting("code")
        .isEqualTo("DIAGNOSTIC_NOT_FOUND");
  }

  @Test
  void foreignStudentCannotProbeAssignmentEvenWhenEnrollmentIntegrationIsUnavailable() {
    bank(1);
    Diagnostic diagnostic = start();
    when(store.findForUpdate(workspace, diagnostic.id())).thenReturn(Optional.of(diagnostic));
    when(classrooms.enrollmentAvailable()).thenReturn(false);
    UUID foreignStudent = UUID.randomUUID();
    when(rbac.hasEffectivePermission(foreignStudent, workspace, "ASSESSMENT_TAKE"))
        .thenReturn(true);
    assertThatThrownBy(
            () ->
                service.submit(
                    new TenantContext(workspace, foreignStudent, "test"),
                    diagnostic.id(),
                    Map.of()))
        .isInstanceOf(DiagnosticException.class)
        .extracting("code")
        .isEqualTo("DIAGNOSTIC_NOT_FOUND");
  }

  @Test
  void revokedPermissionBlocksExistingTokenAndGeneration() {
    when(rbac.hasEffectivePermission(teacher, workspace, "ASSESSMENT_MANAGE")).thenReturn(false);
    assertThatThrownBy(this::start)
        .isInstanceOf(DiagnosticException.class)
        .extracting("code")
        .isEqualTo("DIAGNOSTIC_ACCESS_DENIED");
    verifyNoInteractions(store);
  }

  @Test
  void listOnlyReturnsOwnStudentDiagnostics() {
    TenantContext studentTenant = new TenantContext(workspace, student, "test");
    when(store.findAll(workspace, student)).thenReturn(List.of());
    assertThat(service.list(studentTenant)).isEmpty();
    verify(store).findAll(workspace, student);
    verify(store, never()).findAll(workspace, null);
  }

  @Test
  void startRetriesReuseTheSameDiagnosticAndConflictingPayloadFails() {
    bank(6);
    UUID key = UUID.randomUUID();
    Diagnostic first =
        service.start(
            tenant,
            classroomId,
            "student@example.test",
            "Toán",
            List.of("Hàm số"),
            true,
            List.of(new UUID(0, 1)),
            key);
    when(store.findForUpdate(workspace, first.id())).thenReturn(Optional.of(first));
    assertThat(
            service.start(
                tenant,
                classroomId,
                "student@example.test",
                "Toán",
                List.of("Hàm số"),
                true,
                List.of(new UUID(0, 1)),
                key))
        .isEqualTo(first);
    assertThatThrownBy(
            () ->
                service.start(
                    tenant,
                    classroomId,
                    "student@example.test",
                    "Toán",
                    List.of("Phương trình"),
                    true,
                    List.of(new UUID(0, 1)),
                    key))
        .isInstanceOf(DiagnosticException.class)
        .extracting("code")
        .isEqualTo("DIAGNOSTIC_REQUEST_CONFLICT");
    verify(store, times(1)).save(any());
  }
}
