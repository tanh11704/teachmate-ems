import type { ReactNode } from "react";
import { AuthContext } from "./AuthContext";
import { useAuthSessionController, type AuthSessionOptions } from "./useAuthSessionController";

export function AuthProvider({
  children,
  ...options
}: AuthSessionOptions & { children: ReactNode }) {
  const { auth, initializing } = useAuthSessionController(options);

  return (
    <AuthContext.Provider value={auth}>
      {initializing ? <p role="status">Đang khôi phục phiên đăng nhập…</p> : children}
    </AuthContext.Provider>
  );
}
