import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
export function createSchoolGuardianInvitation(
  base: string,
  session: LoginSession,
  tenantId: string,
  classroomId: string,
  enrollmentId: string,
  parentEmail: string,
) {
  return requestApi<{ invitation: { id: string; expiresAt: string }; emailDelivered: boolean }>(
    base,
    "/api/v1/guardian-links/school/invitations",
    {
      method: "POST",
      headers: {
        Authorization: `Bearer ${session.accessToken}`,
        "X-Tenant-Id": tenantId,
        "Content-Type": "application/json",
        "Idempotency-Key": crypto.randomUUID(),
      },
      body: JSON.stringify({ classroomId, enrollmentId, parentEmail }),
    },
  );
}
