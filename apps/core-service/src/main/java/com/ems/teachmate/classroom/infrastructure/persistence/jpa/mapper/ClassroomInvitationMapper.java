package com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper;

import com.ems.teachmate.classroom.domain.model.ClassroomInvitation;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.ClassroomInvitationEntity;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface ClassroomInvitationMapper {
  ClassroomInvitation toDomain(ClassroomInvitationEntity entity);

  ClassroomInvitationEntity toEntity(ClassroomInvitation invitation);
}
