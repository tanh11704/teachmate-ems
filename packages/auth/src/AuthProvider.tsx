import { useEffect, useState, type ReactNode } from "react";
import { AuthContext } from "./AuthContext";
import {
  requestGoogleSession,
  requestSession,
  type AuthMode,
  type LoginSession,
  type Workspace,
} from "./index";

function restoreSession(key: string, workspace: Workspace): LoginSession | null {
  if (typeof window === "undefined") return null;
  try {
    const value = window.sessionStorage.getItem(key);
    if (!value) return null;
    const session = JSON.parse(value) as LoginSession;
    if (
      !session.accessToken ||
      session.user?.workspace !== workspace ||
      Date.parse(session.expiresAt) <= Date.now()
    ) {
      window.sessionStorage.removeItem(key);
      return null;
    }
    return session;
  } catch {
    window.sessionStorage.removeItem(key);
    return null;
  }
}

export function AuthProvider({
  baseUrl,
  workspace,
  googleClientId,
  children,
}: {
  baseUrl: string;
  workspace: Workspace;
  googleClientId?: string;
  children: ReactNode;
}) {
  const storageKey = `teachmate.auth.${workspace.toLowerCase()}`;
  const [session, setSession] = useState<LoginSession | null>(() =>
    restoreSession(storageKey, workspace),
  );

  useEffect(() => {
    if (!session) {
      window.sessionStorage.removeItem(storageKey);
      return;
    }
    window.sessionStorage.setItem(storageKey, JSON.stringify(session));
    const remaining = Date.parse(session.expiresAt) - Date.now();
    if (remaining <= 0) {
      setSession(null);
      return;
    }
    const timeout = window.setTimeout(() => setSession(null), remaining);
    return () => window.clearTimeout(timeout);
  }, [session, storageKey]);

  async function authenticate(mode: AuthMode, email: string, password: string) {
    const next = await requestSession(baseUrl, mode, { email, password, workspace });
    setSession(next);
  }

  async function authenticateWithGoogle(credential: string) {
    setSession(await requestGoogleSession(baseUrl, credential, workspace));
  }

  return (
    <AuthContext.Provider
      value={{
        session,
        authenticate,
        authenticateWithGoogle,
        googleClientId,
        logout: () => setSession(null),
      }}
    >
      {children}
    </AuthContext.Provider>
  );
}
