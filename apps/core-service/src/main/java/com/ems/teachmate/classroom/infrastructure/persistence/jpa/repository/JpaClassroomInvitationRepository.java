package com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.classroom.application.query.ClassroomInvitationView;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomInvitationEntity;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface JpaClassroomInvitationRepository
    extends JpaRepository<ClassroomInvitationEntity, UUID> {
  List<ClassroomInvitationEntity>
      findByWorkspaceIdAndClassroomIdAndStudentIdInAndAcceptedAtIsNullAndRetiredFalse(
          UUID workspaceId, UUID classroomId, Collection<UUID> studentIds);

  Optional<ClassroomInvitationEntity> findByIdAndStudentId(UUID id, UUID studentId);

  // Account-scoped inbox: derive the teacher workspace from the invitation, never the header.
  @Query(
      "select new com.ems.teachmate.classroom.application.query.ClassroomInvitationView(i.id,c.id,c.name,c.subject,i.createdAt,i.expiresAt) from ClassroomInvitationEntity i join ClassroomEntity c on c.id=i.classroomId and c.workspaceId=i.workspaceId where i.studentId=:studentId and i.acceptedAt is null and i.retired=false and i.expiresAt>:now and c.status=com.ems.teachmate.classroom.domain.model.ClassroomStatus.ACTIVE order by i.createdAt desc,i.id desc")
  Page<ClassroomInvitationView> inbox(UUID studentId, Instant now, Pageable pageable);
}
