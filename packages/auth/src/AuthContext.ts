import { createContext, useContext } from "react";
import type { AuthMode, LoginSession } from "./index";

export type AuthContextValue = {
  session: LoginSession | null;
  register: (email: string, password: string) => Promise<void>;
  confirmEmail: (token: string, password: string) => Promise<void>;
  resendVerification: (email: string) => Promise<void>;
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
