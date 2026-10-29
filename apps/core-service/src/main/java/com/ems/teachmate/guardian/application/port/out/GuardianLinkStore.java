package com.ems.teachmate.guardian.application.port.out;

import com.ems.teachmate.guardian.domain.model.GuardianLink;
import java.util.*;

public interface GuardianLinkStore {
  GuardianLink save(GuardianLink link);

  boolean insertActive(GuardianLink link);

  List<GuardianLink> findActiveByParent(UUID parentId);

  Optional<GuardianLink> findActiveByParentAndStudent(UUID parentId, UUID studentId);

  Optional<GuardianLink> findByIdAndParty(UUID id, UUID partyId);

  Optional<GuardianLink> findByIdAndPartyForUpdate(UUID id, UUID partyId);

  List<GuardianLink> findHistoryByParent(UUID parentId);

  List<GuardianLink> findAllByStudent(UUID studentId);
}
