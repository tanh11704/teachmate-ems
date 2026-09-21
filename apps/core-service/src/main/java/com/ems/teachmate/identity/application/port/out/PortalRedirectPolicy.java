package com.ems.teachmate.identity.application.port.out;

import com.ems.teachmate.identity.domain.model.Portal;

public interface PortalRedirectPolicy {
  boolean allows(Portal portal, String redirectUri);
}
