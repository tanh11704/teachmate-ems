package com.ems.teachmate.guardian.application.port.in;

import com.ems.teachmate.guardian.application.command.*;
import com.ems.teachmate.guardian.application.query.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.UUID;

public interface GuardianAccessUseCase {
  boolean canReadStudent(TenantContext parentTenant, UUID studentId);
}
