package com.ems.teachmate.assessment.application.port.out;

import com.ems.teachmate.assessment.domain.model.*;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.*;

public interface AssessmentStore {
  List<Assessment> findAll(TenantContext tenant);

  Optional<Assessment> find(TenantContext tenant, UUID id);

  Optional<Assessment> findForUpdate(TenantContext tenant, UUID id);

  Optional<PolicySnapshot> snapshot(TenantContext tenant, UUID id, int version);

  Assessment create(TenantContext tenant, Assessment assessment);

  Assessment update(TenantContext tenant, Assessment assessment);
}
