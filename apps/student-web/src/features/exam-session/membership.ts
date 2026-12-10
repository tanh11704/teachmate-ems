import type { LoginSession } from "@teachmate/auth";

export function attemptMembership(session: LoginSession) {
  const memberships = session.user.memberships.filter(
    ({ roles, permissions }) =>
      roles.includes("STUDENT") && permissions.includes("ASSESSMENT_TAKE"),
  );
  return (
    memberships.find(({ permissions }) => permissions.includes("ASSESSMENT_READ")) ?? memberships[0]
  );
}
