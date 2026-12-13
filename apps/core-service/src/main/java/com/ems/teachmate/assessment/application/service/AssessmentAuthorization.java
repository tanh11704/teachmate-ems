package com.ems.teachmate.assessment.application.service;

import com.ems.teachmate.assessment.application.port.out.WorkspacePermissions;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyError;
import com.ems.teachmate.assessment.domain.exception.AssessmentPolicyException;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class AssessmentAuthorization {
  private final WorkspacePermissions permissions;

  public AssessmentAuthorization(WorkspacePermissions permissions) {
    this.permissions = permissions;
  }

  // ASSESSMENT_READ is also granted to learners for assigned work, so configuration (including
  // unpublished schedules) is limited to people who manage or review assessments.
  public void requireConfigurationRead(TenantContext tenant) {
    requireAny(tenant, List.of("ASSESSMENT_MANAGE", "ASSESSMENT_REVIEW"));
  }

  public void requireManage(TenantContext tenant) {
    requireAny(tenant, List.of("ASSESSMENT_MANAGE"));
  }

  public void requireAnalyticsRead(TenantContext tenant) {
    requireAny(tenant, List.of("LEARNER_ANALYTICS_READ"));
  }

  public void requireAssignmentRead(TenantContext tenant) {
    requireConfigurationRead(tenant);
    requireAny(tenant, List.of("CLASSROOM_READ"));
  }

  public void requireAssign(TenantContext tenant) {
    requireManage(tenant);
  }

  public boolean canReadContent(TenantContext tenant) {
    return permissions.has(tenant, "CONTENT_READ");
  }

  public void requirePublish(TenantContext tenant) {
    for (String permission : List.of("ASSESSMENT_MANAGE", "CONTENT_READ", "CONTENT_AUTHOR"))
      if (!permissions.has(tenant, permission))
        throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
  }

  // Effective permissions come from the database: an ACTIVE membership in this workspace, role
  // grants and account overrides. Roles are not listed here, so custom roles work.
  private void requireAny(TenantContext tenant, List<String> required) {
    boolean granted = required.stream().anyMatch(permission -> permissions.has(tenant, permission));
    if (!granted)
      throw new AssessmentPolicyException(AssessmentPolicyError.ASSESSMENT_ACCESS_DENIED, null);
  }
}
