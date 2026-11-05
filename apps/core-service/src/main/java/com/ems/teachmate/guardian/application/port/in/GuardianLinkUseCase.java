package com.ems.teachmate.guardian.application.port.in;

import com.ems.teachmate.guardian.application.command.*;
import com.ems.teachmate.guardian.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface GuardianLinkUseCase {
  java.util.List<LinkedChildView> listChildren(TenantContext tenant);

  LinkedChildView getChild(TenantContext tenant, UUID studentId);

  java.util.List<GuardianLinkHistoryView> historyForParent(TenantContext tenant);

  java.util.List<GuardianLinkHistoryView> linksForStudent(TenantContext tenant);

  GuardianLinkHistoryView revoke(RevokeGuardianLinkCommand command);
}
