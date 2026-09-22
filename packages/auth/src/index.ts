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
  roles: Role[];
  portals?: Portal[];
  permissions: Permission[];
};
export type AuthUser = { id: string; email: string; memberships: Membership[] };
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
  if (mode === "register" && credentials.workspace === "ADMIN") {
    throw new Error("Không thể tự đăng ký tài khoản quản trị hệ thống.");
  }
  let response: Response;
  try {
    response = await fetch(`${baseUrl}/api/v1/auth/${mode}`, {
      method: "POST",
      credentials: "include",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(
        mode === "login"
          ? { email: credentials.email, password: credentials.password }
          : {
              email: credentials.email,
              password: credentials.password,
              intent: onboardingIntent[credentials.workspace as Exclude<Workspace, "ADMIN">],
            },
      ),
    });
  } catch {
    throw new Error("Không thể kết nối máy chủ. Vui lòng thử lại.");
  }
  if (!response.ok) {
    if (response.status === 401) throw new Error("Email hoặc mật khẩu không đúng.");
    if (response.status === 409) throw new Error("Không thể tạo tài khoản với email này.");
    if (response.status === 422)
      throw new Error("Thông tin chưa hợp lệ. Mật khẩu cần ít nhất 12 ký tự.");
    throw new Error("Không thể xác thực lúc này. Vui lòng thử lại.");
  }
  const session = (await response.json()) as LoginSession;
  return session;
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
    ? "ExamTwin Educator"
    : workspace === "STUDENT"
      ? "ExamTwin Student"
      : workspace === "PARENT"
        ? "ExamTwin Parent"
        : "ExamTwin Admin";
}

export async function requestPortalRedirect(
  baseUrl: string,
  accessToken: string,
  portal: Portal,
  redirectUri: string,
): Promise<string> {
  const response = await fetch(`${baseUrl}/api/v1/auth/authorization-codes`, {
    method: "POST",
    credentials: "include",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${accessToken}`,
    },
    body: JSON.stringify({ portal, redirectUri }),
  });
  if (!response.ok) throw new Error("Không thể mở không gian đã chọn.");
  const result = (await response.json()) as { redirectUrl: string };
  return result.redirectUrl;
}

export async function exchangeAuthorizationCode(
  baseUrl: string,
  code: string,
  redirectUri: string,
): Promise<LoginSession> {
  const response = await fetch(`${baseUrl}/api/v1/auth/token`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ code, redirectUri }),
  });
  if (!response.ok) throw new Error("Mã đăng nhập đã hết hạn hoặc đã được sử dụng.");
  return (await response.json()) as LoginSession;
}

export async function requestGoogleSession(
  baseUrl: string,
  credential: string,
  workspace: Workspace,
): Promise<LoginSession> {
  if (workspace === "ADMIN") {
    throw new Error("Tài khoản quản trị phải được cấp trước khi đăng nhập bằng Google.");
  }
  const response = await fetch(`${baseUrl}/api/v1/auth/google`, {
    method: "POST",
    credentials: "include",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ credential, intent: onboardingIntent[workspace] }),
  });
  if (!response.ok) throw new Error("Không thể đăng nhập bằng Google.");
  return (await response.json()) as LoginSession;
}

const refreshRequests = new Map<string, Promise<LoginSession>>();

export function refreshSession(baseUrl: string): Promise<LoginSession> {
  const existing = refreshRequests.get(baseUrl);
  if (existing) return existing;
  const request = fetch(`${baseUrl}/api/v1/auth/refresh`, {
    method: "POST",
    credentials: "include",
  }).then(async (response) => {
    if (!response.ok) throw new Error("Phiên đăng nhập đã hết hạn.");
    return (await response.json()) as LoginSession;
  });
  refreshRequests.set(baseUrl, request);
  const release = () => globalThis.setTimeout(() => refreshRequests.delete(baseUrl), 1_000);
  void request.then(release, release);
  return request;
}

export async function requestLogout(baseUrl: string) {
  await fetch(`${baseUrl}/api/v1/auth/logout`, {
    method: "POST",
    credentials: "include",
  });
}
