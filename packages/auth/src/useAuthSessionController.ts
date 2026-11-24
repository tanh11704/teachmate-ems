import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { AuthContextValue } from "./AuthContext";
import {
  exchangeAuthorizationCode,
  requestGoogleSession,
  requestSession,
  requestRegistration,
  confirmEmailVerification,
  resendEmailVerification,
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
  /**
   * Try to restore a session on load even without this origin's session hint. Only the central
   * identity app needs this: portals without a hint redirect there, and it must still recognise a
   * browser whose refresh cookie predates the hint.
   */
  restoreWithoutHint?: boolean;
};

export function useAuthSessionController({
  baseUrl,
  workspace,
  googleClientId,
  enforcePortalAccess = true,
  restoreWithoutHint = false,
}: AuthSessionOptions): { auth: AuthContextValue; initializing: boolean } {
  const [session, setSession] = useState<LoginSession | null>(null);
  // Tăng khi logout bắt đầu để bỏ qua kết quả refresh đã khởi chạy trước đó.
  const sessionVersion = useRef(0);
  const [initializing, setInitializing] = useState(true);

  const acceptSession = useCallback(
    (next: LoginSession) => {
      if (enforcePortalAccess) ensurePortalAccess(next, workspace);
      setSession(next);
      setSessionHint(true);
    },
    [enforcePortalAccess, workspace],
  );

  useEffect(() => {
    const isAuthorizationCallback =
      window.location.pathname.endsWith("/auth/callback") &&
      new URLSearchParams(window.location.search).has("code");
    clearLocalSessions(false);
    // Without a hint this browser never held a session here, so a refresh can only return 401:
    // skip it instead of spending the shared session rate-limit bucket on anonymous visitors.
    if (isAuthorizationCallback || (!restoreWithoutHint && !hasSessionHint())) {
      setInitializing(false);
      return;
    }
    let active = true;
    const version = sessionVersion.current;
    void refreshSession(baseUrl)
      .then((next) => {
        if (active && version === sessionVersion.current) acceptSession(next);
      })
      .catch((error: unknown) => {
        forgetEndedSession(error);
        if (active && version === sessionVersion.current) setSession(null);
      })
      .finally(() => {
        if (active) setInitializing(false);
      });
    return () => {
      active = false;
    };
    // Refresh once when this provider is mounted; scheduled rotation is handled below.
  }, [acceptSession, baseUrl, restoreWithoutHint]);

  useEffect(() => {
    if (!session) return;
    const version = sessionVersion.current;
    let active = true;
    const rotate = () =>
      void refreshSession(baseUrl)
        .then((next) => {
          if (active && version === sessionVersion.current) acceptSession(next);
        })
        .catch((error: unknown) => {
          forgetEndedSession(error);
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

  const register = useCallback(
    (email: string, password: string) =>
      requestRegistration(baseUrl, { email, password, workspace }),
    [baseUrl, workspace],
  );
  const confirmEmail = useCallback(
    async (token: string, password: string) =>
      acceptSession(await confirmEmailVerification(baseUrl, token, password)),
    [acceptSession, baseUrl],
  );
  const resendVerification = useCallback(
    (email: string) => resendEmailVerification(baseUrl, email),
    [baseUrl],
  );
  const authenticate = useCallback(
    async (mode: AuthMode, email: string, password: string) => {
      if (mode === "register") await register(email, password);
      else acceptSession(await requestSession(baseUrl, "login", { email, password, workspace }));
    },
    [acceptSession, baseUrl, workspace, register],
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
    setSessionHint(false);
    setSession(null);
  }, [baseUrl]);

  const auth = useMemo<AuthContextValue>(
    () => ({
      session,
      register,
      confirmEmail,
      resendVerification,
      authenticate,
      authenticateWithGoogle,
      completeAuthorization,
      googleClientId,
      reloadSession,
      logout,
    }),
    [
      session,
      register,
      confirmEmail,
      resendVerification,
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

// Non-secret, per-origin marker: "this portal held a session in this browser". It is only a hint
// to attempt a refresh; the httpOnly refresh cookie remains the sole proof of a session.
const sessionHintKey = "teachmate.session-hint";

function hasSessionHint() {
  try {
    return window.localStorage.getItem(sessionHintKey) === "1";
  } catch {
    return true; // Storage unavailable: fall back to always attempting a refresh.
  }
}

function setSessionHint(present: boolean) {
  try {
    if (present) window.localStorage.setItem(sessionHintKey, "1");
    else window.localStorage.removeItem(sessionHintKey);
  } catch {
    // Storage unavailable; the hint is an optimisation only.
  }
}

// Only a definitive rejection ends the session. Network failures and 5xx keep the hint, so a
// temporary outage does not silently log the user out on their next page load.
function forgetEndedSession(error: unknown) {
  if (error instanceof ApiError && (error.status === 401 || error.status === 403))
    setSessionHint(false);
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
    throw new Error("Tài khoản chưa được cấp quyền truy cập không gian TeachMate nào.");
  throw new Error(
    `Tài khoản của bạn thuộc ${portalName(available)}. Vui lòng tiếp tục tại đúng cổng.`,
  );
}
