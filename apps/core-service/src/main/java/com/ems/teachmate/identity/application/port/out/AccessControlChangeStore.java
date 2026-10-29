package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.application.query.AccessControlChangePage;
import com.ems.teachmate.identity.application.query.AccessControlChangeQuery;
import com.ems.teachmate.identity.domain.model.AccessControlChange;

public interface AccessControlChangeStore {
  AccessControlChange append(AccessControlChange change);

  AccessControlChangePage find(AccessControlChangeQuery query);
}
