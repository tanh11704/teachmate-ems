import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import type { AuthContextValue } from "./AuthContext";
import {
  exchangeAuthorizationCode,
  requestGoogleSession,
  requestSession,
  hasPortalAccess,
  availablePortals,
  portalName,
  refreshSession,
  requestLogout,
  type AuthMode,
  type LoginSession,
  type Workspace,
} from "./index";

export type AuthSessionOptions = {
  baseUrl: string;
  workspace: Workspace;
  googleClientId?: string;
  enforcePortalAccess?: boolean;
};

export function useAuthSessionController({
  baseUrl,
  workspace,
  googleClientId,
  enforcePortalAccess = true,
}: AuthSessionOptions): { auth: AuthContextValue; initializing: boolean } {
  const [session, setSession] = useState<LoginSession | null>(null);
  // Tăng khi logout bắt đầu để bỏ qua kết quả refresh đã khởi chạy trước đó.
  const sessionVersion = useRef(0);
  const [initializing, setInitializing] = useState(true);

  const acceptSession = useCallback(
    (next: LoginSession) => {
      if (enforcePortalAccess) ensurePortalAccess(next, workspace);
      setSession(next);
    },
    [enforcePortalAccess, workspace],
  );

  useEffect(() => {
    const isAuthorizationCallback =
      window.location.pathname.endsWith("/auth/callback") &&
      new URLSearchParams(window.location.search).has("code");
    clearLocalSessions(false);
    if (isAuthorizationCallback) {
      setInitializing(false);
      return;
    }
    let active = true;
    const version = sessionVersion.current;
    void refreshSession(baseUrl)
      .then((next) => {
        if (active && version === sessionVersion.current) acceptSession(next);
      })
      .catch(() => {
        if (active && version === sessionVersion.current) setSession(null);
      })
      .finally(() => {
        if (active) setInitializing(false);
      });
    return () => {
      active = false;
    };
    // Refresh once when this provider is mounted; scheduled rotation is handled below.
  }, [acceptSession, baseUrl]);

  useEffect(() => {
    if (!session) return;
    const version = sessionVersion.current;
    let active = true;
    const rotate = () =>
      void refreshSession(baseUrl)
        .then((next) => {
          if (active && version === sessionVersion.current) acceptSession(next);
        })
        .catch(() => {
          if (active && version === sessionVersion.current) setSession(null);
        });
    const remaining = Date.parse(session.expiresAt) - Date.now() - 30_000;
    if (remaining <= 0) rotate();
    const timeout = remaining > 0 ? window.setTimeout(rotate, remaining) : undefined;
    return () => {
      active = false;
      window.clearTimeout(timeout);
    };
  }, [acceptSession, baseUrl, session]);

  const authenticate = useCallback(
    async (mode: AuthMode, email: string, password: string) =>
      acceptSession(await requestSession(baseUrl, mode, { email, password, workspace })),
    [acceptSession, baseUrl, workspace],
  );

  const authenticateWithGoogle = useCallback(
    async (credential: string) =>
      acceptSession(await requestGoogleSession(baseUrl, credential, workspace)),
    [acceptSession, baseUrl, workspace],
  );

  const completeAuthorization = useCallback(
    async (code: string, redirectUri: string) =>
      acceptSession(await exchangeAuthorizationCode(baseUrl, code, redirectUri)),
    [acceptSession, baseUrl],
  );

  const reloadSession = useCallback(async () => {
    const version = sessionVersion.current;
    const next = await refreshSession(baseUrl);
    if (version === sessionVersion.current) acceptSession(next);
  }, [acceptSession, baseUrl]);

  const logout = useCallback(async () => {
    sessionVersion.current += 1;
    try {
      await requestLogout(baseUrl);
    } catch (error) {
      // Server chưa thu hồi phiên: giữ trạng thái đăng nhập để người dùng thử lại, thay vì báo
      // đã đăng xuất rồi tự đăng nhập lại khi tải trang. Đổi identity để lịch refresh chạy lại.
      setSession((current) => (current ? { ...current } : current));
      throw error;
    }
    clearLocalSessions();
    setSession(null);
  }, [baseUrl]);

  const auth = useMemo<AuthContextValue>(
    () => ({
      session,
      authenticate,
      authenticateWithGoogle,
      completeAuthorization,
      googleClientId,
      reloadSession,
      logout,
    }),
    [
      session,
      authenticate,
      authenticateWithGoogle,
      completeAuthorization,
      googleClientId,
      reloadSession,
      logout,
    ],
  );

  return { initializing, auth };
}

function clearLocalSessions(includeWorkspace = true) {
  if (typeof window === "undefined") return;
  Object.keys(window.sessionStorage)
    .filter(
      (key) =>
        key.startsWith("teachmate.auth.") ||
        (includeWorkspace && key.startsWith("teachmate.active-workspace.")),
    )
    .forEach((key) => window.sessionStorage.removeItem(key));
}

function ensurePortalAccess(session: LoginSession, requested: Workspace) {
  if (hasPortalAccess(session, requested)) return;
  const available = availablePortals(session)[0];
  if (!available)
    throw new Error("Tài khoản chưa được cấp quyền truy cập không gian ExamTwin nào.");
  throw new Error(
    `Tài khoản của bạn thuộc ${portalName(available)}. Vui lòng tiếp tục tại đúng cổng.`,
  );
}
