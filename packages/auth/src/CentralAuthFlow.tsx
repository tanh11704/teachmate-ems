import { useEffect, useRef, useState } from "react";
import { callbackDestination } from "./callbackNavigation";
import { useAuthSession } from "./AuthContext";

export function CentralAuthRedirect({
  authUrl,
  path = "login",
}: {
  authUrl: string;
  path?: "login" | "register";
}) {
  useEffect(() => window.location.replace(`${authUrl}/${path}`), [authUrl, path]);
  return <p className="p-8">Đang chuyển đến TeachMate Identity…</p>;
}

export function AuthorizationCallback({ redirectTo = "/" }: { redirectTo?: string }) {
  const auth = useAuthSession();
  const started = useRef(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (started.current || !auth) return;
    started.current = true;
    const code = new URLSearchParams(window.location.search).get("code");
    if (!code) {
      setError("Thiếu mã đăng nhập.");
      return;
    }
    auth
      .completeAuthorization(code, `${window.location.origin}/auth/callback`)
      .then(() => window.location.replace(callbackDestination(redirectTo, window.location.origin)))
      .catch((reason: unknown) =>
        setError(reason instanceof Error ? reason.message : "Không thể đăng nhập."),
      );
  }, [auth, redirectTo]);

  return <p className={error ? "text-danger p-8" : "p-8"}>{error || "Đang hoàn tất đăng nhập…"}</p>;
}
