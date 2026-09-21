import { createContext, useContext, useEffect, useState, type ReactNode } from "react";
import {
  requestGoogleSession,
  requestSession,
  type AuthMode,
  type LoginSession,
  type Workspace,
} from "./index";

type AuthContextValue = {
  session: LoginSession | null;
  authenticate: (mode: AuthMode, email: string, password: string) => Promise<void>;
  authenticateWithGoogle: (credential: string) => Promise<void>;
  googleClientId?: string;
  logout: () => void;
};

const AuthContext = createContext<AuthContextValue | null>(null);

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
  const [session, setSession] = useState<LoginSession | null>(null);

  useEffect(() => {
    if (!session) return;
    const remaining = Date.parse(session.expiresAt) - Date.now();
    if (remaining <= 0) {
      setSession(null);
      return;
    }
    const timeout = window.setTimeout(() => setSession(null), remaining);
    return () => window.clearTimeout(timeout);
  }, [session]);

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

export function useAuthSession() {
  return useContext(AuthContext);
}
