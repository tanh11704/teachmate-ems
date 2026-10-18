package com.ems.teachmate.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.ems.teachmate.identity.application.port.out.AccountStore;
import com.ems.teachmate.identity.application.port.out.MembershipStore;
import com.ems.teachmate.identity.application.port.out.RbacStore;
import com.ems.teachmate.identity.application.service.AccountDirectoryService;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountDirectoryServiceTests {
  @Test
  void classroomReadPermissionAloneDoesNotExposeAnyStudentEmail() {
    AccountStore accounts = mock(AccountStore.class);
    MembershipStore memberships = mock(MembershipStore.class);
    RbacStore permissions = mock(RbacStore.class);
    TenantContext tenant =
        new TenantContext(UUID.randomUUID(), UUID.randomUUID(), "test-roster-privacy");
    AccountDirectoryService directory =
        new AccountDirectoryService(accounts, permissions, memberships);
    assertThat(directory.emailsByIds(tenant, List.of(UUID.randomUUID()))).isEmpty();
    verifyNoInteractions(accounts);
  }
}
