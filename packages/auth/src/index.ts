import { ApiError, requestApi } from "@teachmate/api-client";

export type AuthSession = {
  accessToken: string;
  expiresAt: number;
};

export const isSessionValid = (session?: AuthSession): session is AuthSession =>
  Boolean(session && session.expiresAt > Date.now());

export type Workspace = "TEACHER" | "STUDENT" | "PARENT" | "ADMIN";
export type Portal = "EDUCATOR" | "STUDENT" | "PARENT" | "ADMIN";
export type OnboardingIntent = "TEACHING" | "LEARNING" | "PARENTING";
export type Role = string;
export type Permission = string;
export type Membership = {
  workspaceId: string;
  workspaceName: string;
  workspaceType: "PERSONAL" | "ORGANIZATION" | "PLATFORM" | "ACCOUNT";
  roles: Role[];
  portals?: Portal[];
  permissions: Permission[];
};
export type AuthUser = {
  id: string;
  email: string;
  displayName?: string | null;
  avatarUrl: string;
  memberships: Membership[];
};
export type LoginSession = { accessToken: string; expiresAt: string; user: AuthUser };
export type AuthMode = "login" | "register";

const onboardingIntent: Record<Exclude<Workspace, "ADMIN">, OnboardingIntent> = {
  TEACHER: "TEACHING",
  STUDENT: "LEARNING",
  PARENT: "PARENTING",
};

export async function requestSession(
  baseUrl: string,
  mode: AuthMode,
  credentials: { email: string; password: string; workspace: Workspace },
): Promise<LoginSession> {
  if (mode !== "login") throw new Error("Đăng ký cần xác minh email trước khi đăng nhập.");
  return requestApi<LoginSession>(baseUrl, "/api/v1/auth/login", {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: credentials.email, password: credentials.password }),
  });
}

export async function requestRegistration(
  baseUrl: string,
  credentials: { email: string; password: string; workspace: Workspace },
): Promise<void> {
  if (credentials.workspace === "ADMIN")
    throw new Error("Không thể tự đăng ký tài khoản quản trị hệ thống.");
  await requestApi(baseUrl, "/api/v1/auth/register", {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      email: credentials.email,
      password: credentials.password,
      intent: onboardingIntent[credentials.workspace],
    }),
  });
}

export function confirmEmailVerification(
  baseUrl: string,
  token: string,
  password: string,
): Promise<LoginSession> {
  return requestApi<LoginSession>(baseUrl, "/api/v1/auth/email-verifications/confirm", {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ token, password }),
  });
}

export async function resendEmailVerification(baseUrl: string, email: string): Promise<void> {
  await requestApi(baseUrl, "/api/v1/auth/email-verifications/resend", {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email }),
  });
}

export function hasPortalAccess(session: LoginSession, workspace: Workspace) {
  const requestedPortal: Record<Workspace, Portal> = {
    TEACHER: "EDUCATOR",
    STUDENT: "STUDENT",
    PARENT: "PARENT",
    ADMIN: "ADMIN",
  };
  const allowedRoles: Record<Workspace, Role[]> = {
    TEACHER: ["ORG_OWNER", "ORG_MANAGER", "TEACHER", "REVIEWER"],
    STUDENT: ["STUDENT"],
    PARENT: ["PARENT"],
    ADMIN: ["SYSTEM_ADMIN"],
  };
  return session.user.memberships.some(
    (membership) =>
      membership.portals?.includes(requestedPortal[workspace]) ||
      membership.roles.some((role) => allowedRoles[workspace].includes(role)),
  );
}

export function hasPermission(session: LoginSession, permission: Permission, workspaceId?: string) {
  return session.user.memberships.some(
    (membership) =>
      (!workspaceId || membership.workspaceId === workspaceId) &&
      membership.permissions.includes(permission),
  );
}

export function availablePortals(session: LoginSession): Workspace[] {
  return (["TEACHER", "STUDENT", "PARENT", "ADMIN"] as const).filter((portal) =>
    hasPortalAccess(session, portal),
  );
}

export function portalName(workspace: Workspace) {
  return workspace === "TEACHER"
    ? "TeachMate Educator"
    : workspace === "STUDENT"
      ? "TeachMate Student"
      : workspace === "PARENT"
        ? "TeachMate Parent"
        : "TeachMate Admin";
}

export async function requestPortalRedirect(
  baseUrl: string,
  accessToken: string,
  portal: Portal,
  redirectUri: string,
): Promise<string> {
  const result = await requestApi<{ redirectUrl: string }>(
    baseUrl,
    "/api/v1/auth/authorization-codes",
    {
      method: "POST",
      credentials: "include",
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${accessToken}`,
      },
      body: JSON.stringify({ portal, redirectUri }),
    },
  );
  return result.redirectUrl;
}

export async function exchangeAuthorizationCode(
  baseUrl: string,
  code: string,
  redirectUri: string,
): Promise<LoginSession> {
  return requestApi<LoginSession>(baseUrl, "/api/v1/auth/token", {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ code, redirectUri }),
  });
}

export async function requestGoogleSession(
  baseUrl: string,
  credential: string,
  workspace: Workspace,
): Promise<LoginSession> {
  if (workspace === "ADMIN") {
    throw new Error("Tài khoản quản trị phải được cấp trước khi đăng nhập bằng Google.");
  }
  return requestApi<LoginSession>(baseUrl, "/api/v1/auth/google", {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ credential, intent: onboardingIntent[workspace] }),
  });
}

const refreshRequests = new Map<string, Promise<LoginSession>>();
const refreshConflictRetries = 2;
const refreshConflictDelayMs = 250;

export function refreshSession(baseUrl: string): Promise<LoginSession> {
  const existing = refreshRequests.get(baseUrl);
  if (existing) return existing;
  const request = requestRefresh(baseUrl, refreshConflictRetries);
  refreshRequests.set(baseUrl, request);
  const release = () =>
    globalThis.setTimeout(() => {
      if (refreshRequests.get(baseUrl) === request) refreshRequests.delete(baseUrl);
    }, 1_000);
  void request.then(release, release);
  return request;
}

// Tab hoặc portal khác vừa xoay cùng refresh cookie (409): chờ trình duyệt nhận cookie mới rồi thử lại.
async function requestRefresh(baseUrl: string, retries: number): Promise<LoginSession> {
  try {
    return await requestApi<LoginSession>(baseUrl, "/api/v1/auth/refresh", {
      method: "POST",
      credentials: "include",
    });
  } catch (error) {
    if (retries <= 0 || !(error instanceof ApiError) || error.status !== 409) throw error;
    await new Promise((resolve) => globalThis.setTimeout(resolve, refreshConflictDelayMs));
    return requestRefresh(baseUrl, retries - 1);
  }
}

export async function requestLogout(baseUrl: string) {
  refreshRequests.delete(baseUrl);
  try {
    await requestApi<void>(baseUrl, "/api/v1/auth/logout", {
      method: "POST",
      credentials: "include",
    });
  } finally {
    refreshRequests.delete(baseUrl);
  }
}

export type ProfileMedia = {
  id: string;
  purpose: "ACCOUNT_AVATAR" | "ORGANIZATION_LOGO";
  url: string;
};

export async function uploadProfileImage(
  baseUrl: string,
  session: LoginSession,
  purpose: ProfileMedia["purpose"],
  file: File,
  workspaceId?: string,
) {
  const body = new FormData();
  body.set("purpose", purpose);
  body.set("file", file);
  return requestApi<ProfileMedia>(baseUrl, "/api/v1/media/profile-images", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "Idempotency-Key": crypto.randomUUID(),
      ...(workspaceId ? { "X-Tenant-Id": workspaceId } : {}),
    },
    body,
  });
}

export async function updateAccountAvatar(
  baseUrl: string,
  session: LoginSession,
  mediaId: string | null,
) {
  return requestApi<AuthUser>(baseUrl, "/api/v1/auth/me/avatar", {
    method: "PUT",
    headers: {
      Authorization: `Bearer ${session.accessToken}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({ mediaId }),
  });
}

export async function deleteProfileImage(baseUrl: string, session: LoginSession, mediaId: string) {
  await requestApi<void>(baseUrl, `/api/v1/media/${mediaId}`, {
    method: "DELETE",
    headers: { Authorization: `Bearer ${session.accessToken}` },
  });
}

export function absoluteMediaUrl(baseUrl: string, url: string) {
  return new URL(url, baseUrl).toString();
}

export type AcceptedInvitation = {
  id: string;
  workspaceId: string;
  email: string;
  role: string;
  status: "ACCEPTED";
  expiresAt: string;
  createdAt: string;
  acceptedAt: string;
};

export function acceptWorkspaceInvitation(baseUrl: string, accessToken: string, secret: string) {
  return requestApi<AcceptedInvitation>(baseUrl, "/api/v1/invitations/accept", {
    method: "POST",
    headers: {
      Authorization: `Bearer ${accessToken}`,
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
    },
    body: JSON.stringify({ secret }),
  });
}

export function updateAccountDisplayName(
  baseUrl: string,
  session: LoginSession,
  displayName: string,
) {
  return requestApi<AuthUser>(baseUrl, "/api/v1/auth/me/display-name", {
    method: "PUT",
    headers: { Authorization: `Bearer ${session.accessToken}`, "Content-Type": "application/json" },
    body: JSON.stringify({ displayName }),
  });
}
