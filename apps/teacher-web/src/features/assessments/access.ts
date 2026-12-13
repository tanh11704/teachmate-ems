import { hasPermission, type LoginSession } from "@teachmate/auth";

export type AssessmentAccess = { canRead: boolean; canManage: boolean };

// Mirrors the backend: ASSESSMENT_READ is also held by learners, so configuration reads need
// manage or review; only manage may edit or preview.
export function assessmentAccess(
  session: LoginSession | null | undefined,
  workspaceId: string | null | undefined,
): AssessmentAccess {
  if (!session || !workspaceId) return { canRead: false, canManage: false };
  const canManage = hasPermission(session, "ASSESSMENT_MANAGE", workspaceId);
  const canRead = canManage || hasPermission(session, "ASSESSMENT_REVIEW", workspaceId);
  return { canRead, canManage };
}

export function canReadItemAnalysis(
  session: LoginSession | null | undefined,
  workspaceId?: string,
) {
  return Boolean(
    session &&
    workspaceId &&
    assessmentAccess(session, workspaceId).canRead &&
    hasPermission(session, "LEARNER_ANALYTICS_READ", workspaceId),
  );
}
