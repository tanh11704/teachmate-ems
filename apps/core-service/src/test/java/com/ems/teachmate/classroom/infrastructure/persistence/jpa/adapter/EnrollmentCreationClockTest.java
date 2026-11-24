package com.ems.teachmate.classroom.infrastructure.persistence.jpa.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ems.teachmate.classroom.domain.model.Enrollment;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.entity.EnrollmentEntity;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.mapper.EnrollmentMapper;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaEnrollmentPeriodRepository;
import com.ems.teachmate.classroom.infrastructure.persistence.jpa.repository.JpaEnrollmentRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

class EnrollmentCreationClockTest {
  @Test
  void creationUsesLifecycleClockAndPreservesMicrosecondsForPeriodHistory() {
    Instant now = Instant.parse("2026-10-29T01:00:00.123456789Z");
    Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    JpaEnrollmentRepository enrollments = mock(JpaEnrollmentRepository.class);
    JpaEnrollmentPeriods periods = mock(JpaEnrollmentPeriods.class);
    when(enrollments.saveAndFlush(any(EnrollmentEntity.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    JpaEnrollmentStore store =
        new JpaEnrollmentStore(
            enrollments,
            clock,
            Mappers.getMapper(EnrollmentMapper.class),
            periods,
            mock(JpaEnrollmentPeriodRepository.class),
            mock(org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate.class));
    UUID workspace = UUID.randomUUID();
    UUID classroom = UUID.randomUUID();
    UUID student = UUID.randomUUID();
    Enrollment created = store.create(workspace, classroom, student);
    assertThat(created.joinedAt()).isEqualTo(now.truncatedTo(ChronoUnit.MICROS));
    assertThat(created.joinedAt()).isBeforeOrEqualTo(clock.instant());
    verify(periods).open(workspace, created.id(), created.joinedAt(), student);
  }
}
