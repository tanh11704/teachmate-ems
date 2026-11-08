import { useEffect, useRef, useState, type SubmitEvent } from "react";
import { Link, Navigate, useNavigate } from "react-router-dom";
import { useAuthSession } from "@teachmate/auth/react";
import { ApiError } from "@teachmate/api-client";

export function EmailVerificationPage() {
  const auth = useAuthSession();
  const navigate = useNavigate();
  const token = useRef(new URLSearchParams(window.location.search).get("token") ?? "");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [email, setEmail] = useState("");
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [resend, setResend] = useState(!token.current);
  const [busy, setBusy] = useState(false);
  const [remaining, setRemaining] = useState(0);
  const completing = useRef(false);
  useEffect(() => {
    const url = new URL(window.location.href);
    url.searchParams.delete("token");
    window.history.replaceState(window.history.state, "", url.pathname + url.search + url.hash);
  }, []);
  useEffect(() => {
    if (remaining <= 0) return;
    const timer = window.setTimeout(() => setRemaining((value) => Math.max(0, value - 1)), 1000);
    return () => window.clearTimeout(timer);
  }, [remaining]);
  async function confirm(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!auth || busy) return;
    setBusy(true);
    setError("");
    completing.current = true;
    try {
      await auth.confirmEmail(token.current, password);
      token.current = "";
      setPassword("");
      const pending = window.sessionStorage.getItem("examtwin.pending-invitation");
      navigate(
        pending ? `/invitations/accept?secret=${encodeURIComponent(pending)}` : "/choose-portal",
        { replace: true },
      );
    } catch (reason) {
      completing.current = false;
      setError(reason instanceof Error ? reason.message : "Không thể xác minh email.");
      if (reason instanceof ApiError && reason.status === 422) setResend(true);
    } finally {
      setBusy(false);
    }
  }
  async function send(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!auth || busy || remaining > 0) return;
    setBusy(true);
    setError("");
    setMessage("");
    try {
      await auth.resendVerification(email);
      setRemaining(60);
      setMessage("Nếu tài khoản cần xác minh, email hướng dẫn sẽ được gửi đến hộp thư của bạn.");
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể gửi lại email.");
    } finally {
      setBusy(false);
    }
  }
  if (auth?.session && !completing.current) return <Navigate to="/choose-portal" replace />;
  return (
    <main className="bg-app text-ink grid min-h-screen place-items-center p-6">
      <section className="border-line bg-paper grid w-full max-w-lg gap-5 rounded-lg border p-7">
        <h1 className="text-3xl font-bold">Xác minh email</h1>
        {token.current && (
          <form className="grid gap-3" onSubmit={confirm}>
            <label htmlFor="verification-password">Nhập mật khẩu bạn đã dùng khi đăng ký</label>
            <input
              placeholder="Nhập mật khẩu đã dùng khi đăng ký"
              id="verification-password"
              type={showPassword ? "text" : "password"}
              autoComplete="current-password"
              required
              value={password}
              onChange={(event) => setPassword(event.target.value)}
              className="border-line bg-paper focus:ring-brand-soft rounded-md border px-4 py-3 focus:ring-4"
            />
            <button
              type="button"
              className="text-brand focus-visible:outline-brand inline-flex min-h-11 cursor-pointer items-center justify-self-start bg-transparent px-2 underline underline-offset-4 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
              aria-pressed={showPassword}
              onClick={() => setShowPassword((value) => !value)}
            >
              {showPassword ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
            </button>
            <button
              type="submit"
              disabled={busy}
              className="bg-brand focus-visible:ring-brand-soft cursor-pointer rounded-md px-4 py-3 font-semibold text-white transition focus-visible:outline-none focus-visible:ring-4 hover:enabled:brightness-95 active:enabled:brightness-90 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {busy ? "Đang xử lý…" : "Xác minh email"}
            </button>
          </form>
        )}
        {error && (
          <p role="alert" className="text-danger">
            {error}
          </p>
        )}
        {message && <p role="status">{message}</p>}
        {resend && (
          <form className="grid gap-3" onSubmit={send}>
            {!token.current && (
              <p className="text-muted">
                Nhập email để yêu cầu liên kết xác minh. Liên kết có hiệu lực trong 24 giờ.
              </p>
            )}
            <label htmlFor="verification-email">Email</label>
            <input
              placeholder="Nhập email đã đăng ký"
              id="verification-email"
              type="email"
              autoComplete="email"
              maxLength={254}
              required
              value={email}
              onChange={(event) => setEmail(event.target.value)}
              className="border-line bg-paper focus:ring-brand-soft rounded-md border px-4 py-3 focus:ring-4"
            />
            <button
              type="submit"
              disabled={busy || remaining > 0}
              className="bg-brand focus-visible:ring-brand-soft min-h-12 w-full cursor-pointer rounded-md px-4 py-3 font-semibold text-white transition focus-visible:outline-none focus-visible:ring-4 hover:enabled:brightness-95 active:enabled:brightness-90 disabled:cursor-not-allowed disabled:opacity-60"
            >
              {busy
                ? "Đang gửi…"
                : remaining > 0
                  ? `Gửi lại email xác minh (${remaining}s)`
                  : "Gửi lại email xác minh"}
            </button>
          </form>
        )}
        <Link
          to="/login"
          className="text-brand focus-visible:outline-brand inline-flex min-h-11 cursor-pointer items-center justify-self-start bg-transparent px-2 underline underline-offset-4 focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2"
        >
          Quay lại đăng nhập
        </Link>
      </section>
    </main>
  );
}
