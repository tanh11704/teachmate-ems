package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.in.DiagnosticUseCase;
import com.ems.teachmate.assessment.application.port.out.DiagnosticStore;
import com.ems.teachmate.assessment.application.query.DiagnosticContext;
import com.ems.teachmate.assessment.domain.*;
import com.ems.teachmate.classroom.application.port.in.ClassroomAssessmentAccess;
import com.ems.teachmate.identity.application.port.out.*;
import com.ems.teachmate.identity.domain.model.Account;
import com.ems.teachmate.identity.domain.model.AccountStatus;
import com.ems.teachmate.questionbank.application.port.in.QuestionMetadataUseCase;
import com.ems.teachmate.questionbank.application.query.QuestionView;
import com.ems.teachmate.questionbank.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DiagnosticService implements DiagnosticUseCase {
  private final DiagnosticStore store;
  private final ClassroomAssessmentAccess classrooms;
  private final RbacStore rbac;
  private final AccountStore accounts;
  private final QuestionMetadataUseCase questions;

  public DiagnosticService(
      DiagnosticStore store,
      ClassroomAssessmentAccess classrooms,
      RbacStore rbac,
      AccountStore accounts,
      QuestionMetadataUseCase questions) {
    this.store = store;
    this.classrooms = classrooms;
    this.rbac = rbac;
    this.accounts = accounts;
    this.questions = questions;
  }

  private void permission(TenantContext tenant, String permission) {
    if (!rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), permission))
      throw new DiagnosticException(
          "DIAGNOSTIC_ACCESS_DENIED", "Bạn không có quyền thực hiện thao tác này.");
  }

  @Override
  @Transactional(readOnly = true)
  public DiagnosticContext context(TenantContext tenant) {
    permission(tenant, "ASSESSMENT_MANAGE");

    boolean available = classrooms.enrollmentAvailable();

    return new DiagnosticContext(
        available,
        available ? null : "ENROLLMENT_INTEGRATION_PENDING",
        classrooms.managedClassrooms(tenant).stream()
            .filter(c -> c.status().equals("ACTIVE"))
            .toList());
  }

  private void requireEnrollmentIntegration() {
    if (!classrooms.enrollmentAvailable())
      throw new DiagnosticException(
          "ENROLLMENT_INTEGRATION_PENDING",
          "Chức năng xác thực học sinh tham gia lớp chưa sẵn sàng để giao và làm bài bổ sung. Việc tham gia lớp và bài chung không phụ thuộc Diagnostic.");
  }

  @Override
  @Transactional
  public Diagnostic start(
      TenantContext tenant,
      UUID classroomId,
      String email,
      String subject,
      List<String> concepts,
      boolean scopeConfirmed,
      List<UUID> questionIds,
      UUID requestId) {

    permission(tenant, "ASSESSMENT_MANAGE");
    permission(tenant, "CONTENT_READ");

    if (classroomId == null || !classrooms.canManage(tenant, classroomId))
      throw new DiagnosticException(
          "DIAGNOSTIC_NOT_FOUND", "Không tìm thấy lớp thuộc quyền quản lý.");

    Account student =
        accounts
            .findByEmail(email.trim().toLowerCase(Locale.ROOT))
            .filter(a -> a.status() == AccountStatus.ACTIVE)
            .filter(a -> rbac.hasEffectivePermission(a.id(), tenant.tenantId(), "ASSESSMENT_TAKE"))
            .orElseThrow(
                () ->
                    new DiagnosticException(
                        "DIAGNOSTIC_NOT_FOUND",
                        "Không tìm thấy học sinh đang hoạt động trong không gian này."));

    if (classrooms.managedClassrooms(tenant).stream()
        .noneMatch(
            c ->
                c.id().equals(classroomId)
                    && c.status().equals("ACTIVE")
                    && c.subject().equals(subject.trim())))
      throw new DiagnosticException(
          "INVALID_DIAGNOSTIC_SCOPE", "Chọn lớp đang hoạt động và đúng môn học của lớp.");

    requireEnrollmentIntegration();
    if (!classrooms.hasActiveEnrollment(tenant, classroomId, student.id()))
      throw new DiagnosticException(
          "DIAGNOSTIC_NOT_FOUND", "Học sinh chưa tham gia lớp hoặc đã ngừng tham gia.");

    if (!scopeConfirmed
        || concepts == null
        || concepts.stream().anyMatch(Objects::isNull)
        || questionIds == null
        || questionIds.isEmpty()
        || questionIds.size() > 36
        || questionIds.stream().anyMatch(Objects::isNull)
        || new HashSet<>(questionIds).size() != questionIds.size())
      throw new DiagnosticException(
          "INVALID_DIAGNOSTIC_SCOPE", "Chọn câu hỏi và xác nhận phạm vi lớp đã học.");

    List<String> normalized = concepts.stream().map(String::trim).distinct().toList();

    if (normalized.isEmpty()
        || normalized.size() > 12
        || normalized.stream().anyMatch(String::isBlank))
      throw new DiagnosticException(
          "INVALID_DIAGNOSTIC_SCOPE", "Chọn từ 1 đến 12 khái niệm hợp lệ.");

    UUID id =
        UUID.nameUUIDFromBytes(
            (tenant.tenantId() + ":" + tenant.accountId() + ":" + requestId)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));

    store.lockCreation(id);
    Optional<Diagnostic> existing = store.findForUpdate(tenant.tenantId(), id);
    if (existing.isPresent()) {
      Diagnostic previous = existing.get();
      if (!Objects.equals(previous.classroomId(), classroomId)
          || !previous.items().stream().map(Diagnostic.Item::id).toList().equals(questionIds)
          || !previous.studentId().equals(student.id())
          || !previous.subject().equals(subject.trim())
          || !previous.concepts().equals(normalized))
        throw new DiagnosticException(
            "DIAGNOSTIC_REQUEST_CONFLICT", "Khóa yêu cầu đã được dùng với dữ liệu khác.");
      return previous;
    }
    List<QuestionView> selected =
        questionIds.stream().map(questionId -> questions.get(tenant, questionId)).toList();
    if (selected.stream()
            .anyMatch(
                q ->
                    !q.workspaceId().equals(tenant.tenantId())
                        || q.lifecycle() != QuestionLifecycle.READY
                        || q.type() != QuestionType.MULTIPLE_CHOICE
                        || !q.subject().equals(subject.trim())
                        || q.concepts().stream().noneMatch(normalized::contains)
                        || q.answerItems().stream().filter(AnswerItem::correct).count() != 1)
        || normalized.stream()
            .anyMatch(c -> selected.stream().noneMatch(q -> q.concepts().contains(c))))
      throw new DiagnosticException(
          "INVALID_DIAGNOSTIC_SCOPE", "Câu hỏi phải sẵn sàng và bao phủ đúng phạm vi đã xác nhận.");
    Instant now = Instant.now();
    return store.save(
        new Diagnostic(
            id,
            tenant.tenantId(),
            classroomId,
            student.id(),
            student.email(),
            tenant.accountId(),
            subject.trim(),
            normalized,
            tenant.accountId(),
            now,
            selected.stream().map(q -> item(q, normalized)).toList(),
            Map.of(),
            now,
            null));
  }

  private Diagnostic.Item item(QuestionView q, List<String> scope) {
    return new Diagnostic.Item(
        q.id(),
        q.content(),
        q.concepts().stream().filter(scope::contains).toList(),
        q.answerItems().stream().map(a -> new Diagnostic.Option(a.itemKey(), a.content())).toList(),
        q.answerItems().stream().filter(AnswerItem::correct).findFirst().orElseThrow().itemKey());
  }

  @Override
  @Transactional(readOnly = true)
  public List<Diagnostic> list(TenantContext tenant) {
    if (rbac.hasEffectivePermission(tenant.accountId(), tenant.tenantId(), "ASSESSMENT_MANAGE"))
      return store.findAll(tenant.tenantId(), null).stream()
          .filter(d -> d.classroomId() != null)
          .filter(d -> classrooms.canManage(tenant, d.classroomId()))
          .toList();

    permission(tenant, "ASSESSMENT_TAKE");
    requireEnrollmentIntegration();

    return store.findAll(tenant.tenantId(), tenant.accountId()).stream()
        .filter(d -> d.classroomId() != null)
        .filter(d -> classrooms.hasActiveEnrollment(tenant, d.classroomId(), tenant.accountId()))
        .toList();
  }

  @Override
  @Transactional
  public Diagnostic submit(TenantContext tenant, UUID id, Map<UUID, String> answers) {
    permission(tenant, "ASSESSMENT_TAKE");
    Diagnostic diagnostic = find(tenant, id);
    if (!diagnostic.studentId().equals(tenant.accountId()))
      throw new DiagnosticException("DIAGNOSTIC_NOT_FOUND", "Không tìm thấy bài chẩn đoán.");
    requireEnrollmentIntegration();
    if (!classrooms.hasActiveEnrollment(tenant, diagnostic.classroomId(), tenant.accountId()))
      throw new DiagnosticException("DIAGNOSTIC_NOT_FOUND", "Không tìm thấy bài chẩn đoán.");
    if (diagnostic.completedAt() != null && diagnostic.answers().equals(answers)) return diagnostic;
    return store.save(diagnostic.submit(answers, Instant.now()));
  }

  private Diagnostic find(TenantContext tenant, UUID id) {
    return store
        .findForUpdate(tenant.tenantId(), id)
        .filter(d -> d.classroomId() != null)
        .orElseThrow(
            () -> new DiagnosticException("DIAGNOSTIC_NOT_FOUND", "Không tìm thấy bài chẩn đoán."));
  }
}
