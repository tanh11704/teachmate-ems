import { createContext, useContext } from "react";
import type { AuthMode, LoginSession } from "./index";

export type AuthContextValue = {
  session: LoginSession | null;
  authenticate: (mode: AuthMode, email: string, password: string) => Promise<void>;
  authenticateWithGoogle: (credential: string) => Promise<void>;
  completeAuthorization: (code: string, redirectUri: string) => Promise<void>;
  googleClientId?: string;
  logout: () => Promise<void>;
  reloadSession: () => Promise<void>;
};

export const AuthContext = createContext<AuthContextValue | null>(null);

export function useAuthSession() {
  return useContext(AuthContext);
}
