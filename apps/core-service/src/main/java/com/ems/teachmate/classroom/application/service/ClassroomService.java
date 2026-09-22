package com.ems.teachmate.classroom.application.service;

import com.ems.teachmate.classroom.application.command.CreateClassroomCommand;
import com.ems.teachmate.classroom.application.port.in.ClassroomUseCase;
import com.ems.teachmate.classroom.application.port.out.ClassroomStore;
import com.ems.teachmate.classroom.application.query.ClassroomView;
import com.ems.teachmate.classroom.domain.exception.TeacherWorkspaceAccessDeniedException;
import com.ems.teachmate.classroom.domain.model.Classroom;
import com.ems.teachmate.classroom.domain.model.ClassroomStatus;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClassroomService implements ClassroomUseCase {
  private static final char[] JOIN_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
  private final ClassroomStore classrooms;
  private final MembershipStore memberships;
  private final SecureRandom random = new SecureRandom();

  public ClassroomService(ClassroomStore classrooms, MembershipStore memberships) {
    this.classrooms = classrooms;
    this.memberships = memberships;
  }

  @Transactional
  @Override
  public ClassroomView create(CreateClassroomCommand command) {
    requireTeacher(command.accountId(), command.workspaceId());
    var classroom =
        new Classroom(
            UUID.randomUUID(),
            command.workspaceId(),
            command.accountId(),
            command.name().trim(),
            command.subject().trim(),
            normalizeOptional(command.gradeLevel()),
            uniqueJoinCode(),
            ClassroomStatus.ACTIVE,
            Clock.systemUTC().instant());
    return ClassroomView.from(classrooms.create(classroom));
  }

  @Transactional(readOnly = true)
  @Override
  public List<ClassroomView> findByWorkspace(UUID accountId, UUID workspaceId) {
    requireTeacher(accountId, workspaceId);
    return classrooms.findByWorkspaceId(workspaceId).stream().map(ClassroomView::from).toList();
  }

  private void requireTeacher(UUID accountId, UUID workspaceId) {
    if (!memberships.hasActiveRole(accountId, workspaceId, "TEACHER"))
      throw new TeacherWorkspaceAccessDeniedException();
  }

  private String uniqueJoinCode() {
    for (int attempt = 0; attempt < 10; attempt++) {
      var code = new StringBuilder(8);
      for (int index = 0; index < 8; index++)
        code.append(JOIN_CODE_ALPHABET[random.nextInt(JOIN_CODE_ALPHABET.length)]);
      var candidate = code.toString().toUpperCase(Locale.ROOT);
      if (!classrooms.joinCodeExists(candidate)) return candidate;
    }
    throw new IllegalStateException("Không thể tạo mã tham gia lớp học duy nhất.");
  }

  private static String normalizeOptional(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
