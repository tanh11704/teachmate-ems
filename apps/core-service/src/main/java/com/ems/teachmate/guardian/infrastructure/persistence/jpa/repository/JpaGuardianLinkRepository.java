package com.ems.teachmate.guardian.infrastructure.persistence.jpa.repository;

import com.ems.teachmate.guardian.domain.model.GuardianLinkStatus;
import com.ems.teachmate.guardian.infrastructure.persistence.jpa.entity.GuardianLinkEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.*;
import org.springframework.data.jpa.repository.*;

public interface JpaGuardianLinkRepository extends JpaRepository<GuardianLinkEntity, UUID> {
  List<GuardianLinkEntity> findByParentAccountIdAndStatusOrderByLinkedAtDescIdDesc(
      UUID parentAccountId, GuardianLinkStatus status);

  Optional<GuardianLinkEntity> findByParentAccountIdAndStudentAccountIdAndStatus(
      UUID parentAccountId, UUID studentAccountId, GuardianLinkStatus status);

  @Query(
      "select l from GuardianLinkEntity l where l.id=:id and (l.parentAccountId=:partyId or l.studentAccountId=:partyId)")
  Optional<GuardianLinkEntity> findByIdAndParty(UUID id, UUID partyId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      "select l from GuardianLinkEntity l where l.id=:id and (l.parentAccountId=:partyId or l.studentAccountId=:partyId)")
  Optional<GuardianLinkEntity> lockByIdAndParty(UUID id, UUID partyId);

  List<GuardianLinkEntity> findByParentAccountIdOrderByLinkedAtDescIdDesc(UUID parentAccountId);

  List<GuardianLinkEntity> findByStudentAccountIdOrderByLinkedAtDescIdDesc(UUID studentAccountId);

  @Modifying
  @Query(
      value =
          """
 insert into guardian.links(id,parent_account_id,student_account_id,invitation_id,status,linked_at)
 values (:id,:parentId,:studentId,:invitationId,'ACTIVE',:now)
 on conflict (parent_account_id,student_account_id) where status='ACTIVE' do nothing
 """,
      nativeQuery = true)
  int insertActive(UUID id, UUID parentId, UUID studentId, UUID invitationId, Instant now);
}
