package com.ems.teachmate.classroom.application.port.out;

import com.ems.teachmate.classroom.application.query.ClassroomInvitationPage;
import com.ems.teachmate.classroom.domain.model.ClassroomInvitation;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface ClassroomInvitationStore {
  Map<UUID, ClassroomInvitation> pending(
      UUID workspaceId, UUID classroomId, Collection<UUID> studentIds);

  Optional<ClassroomInvitation> forStudent(UUID invitationId, UUID studentId);

  ClassroomInvitation save(ClassroomInvitation invitation);

  ClassroomInvitationPage list(UUID studentId, Instant now, int page, int size);
}
