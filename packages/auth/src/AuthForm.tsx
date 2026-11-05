import { AnimatePresence, motion } from "framer-motion";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faEye, faEyeSlash } from "@fortawesome/free-solid-svg-icons";
import { useEffect, useState, type SubmitEvent } from "react";
import { useAuthSession } from "./AuthContext";
import type { AuthMode } from "./index";
import { GoogleSignInButton } from "./GoogleSignInButton";

export function AuthForm({
  mode,
  onSuccess,
  onSwitch,
  onRegistered,
}: {
  mode: AuthMode;
  onSuccess: () => void;
  onSwitch: () => void;
  onRegistered?: () => void;
}) {
  const auth = useAuthSession();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [registered, setRegistered] = useState(false);
  const [remaining, setRemaining] = useState(0);
  useEffect(() => {
    if (remaining <= 0) return;
    const timer = window.setTimeout(() => setRemaining((value) => Math.max(0, value - 1)), 1000);
    return () => window.clearTimeout(timer);
  }, [remaining]);
  const [showPassword, setShowPassword] = useState(false);

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!auth || busy) return;
    setBusy(true);
    setError("");
    try {
      if (mode === "register") {
        await auth.register(email, password);
        setPassword("");
        setRegistered(true);
        onRegistered?.();
        setRemaining(60);
      } else {
        await auth.authenticate("login", email, password);
        onSuccess();
      }
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Đã xảy ra lỗi. Vui lòng thử lại.");
    } finally {
      setBusy(false);
    }
  }

  if (registered && mode === "register")
    return (
      <section className="grid gap-4">
        <p role="status">Kiểm tra hộp thư {email} để kích hoạt tài khoản</p>
        <p className="text-muted">Mở liên kết và nhập mật khẩu bạn đã dùng khi đăng ký.</p>
        {error && (
          <p role="alert" className="text-danger">
            {error}
          </p>
        )}
        <button
          type="button"
          disabled={busy || remaining > 0}
          className="bg-brand focus-visible:ring-brand-soft cursor-pointer rounded-md px-4 py-3 font-semibold text-white transition focus-visible:outline-none focus-visible:ring-4 hover:enabled:brightness-95 active:enabled:brightness-90 disabled:cursor-not-allowed disabled:opacity-60"
          onClick={async () => {
            if (!auth || busy || remaining > 0) return;
            setBusy(true);
            setError("");
            try {
              await auth.resendVerification(email);
              setRemaining(60);
            } catch (reason) {
              setError(reason instanceof Error ? reason.message : "Không thể gửi lại email.");
            } finally {
              setBusy(false);
            }
          }}
        >
          {busy ? "Đang gửi…" : remaining > 0 ? `Gửi lại email (${remaining}s)` : "Gửi lại email"}
        </button>
        <button
          type="button"
          className="text-brand hover:bg-brand-soft active:bg-brand/10 focus-visible:ring-brand-soft cursor-pointer justify-self-start rounded-md px-2 py-1 underline underline-offset-4 transition focus-visible:outline-none focus-visible:ring-4"
          onClick={() => {
            setRegistered(false);
            onSwitch();
          }}
        >
          Quay lại đăng nhập
        </button>
      </section>
    );

  return (
    <motion.form
      className="grid gap-3"
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.26, ease: "easeOut" }}
      onSubmit={submit}
    >
      <label className="font-bold" htmlFor="auth-email">
        Email
      </label>
      <input
        className="border-line bg-paper focus:border-brand focus:ring-brand-soft w-full rounded-md border px-4 py-3 font-[inherit] outline-none transition focus:ring-4"
        id="auth-email"
        type="email"
        autoComplete="email"
        required
        maxLength={254}
        value={email}
        onChange={(event) => setEmail(event.target.value)}
      />
      <label className="font-bold" htmlFor="auth-password">
        Mật khẩu
      </label>
      <div className="relative">
        <input
          className="border-line bg-paper focus:border-brand focus:ring-brand-soft w-full rounded-md border px-4 py-3 pr-12 font-[inherit] outline-none transition focus:ring-4"
          id="auth-password"
          type={showPassword ? "text" : "password"}
          autoComplete={mode === "login" ? "current-password" : "new-password"}
          required
          minLength={mode === "register" ? 12 : undefined}
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
        <button
          className="text-muted hover:bg-brand-soft hover:text-brand active:bg-brand/10 focus-visible:ring-brand-soft absolute inset-y-0 right-0 cursor-pointer rounded-md px-4 transition focus-visible:outline-none focus-visible:ring-4"
          type="button"
          aria-label={showPassword ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
          onClick={() => setShowPassword((value) => !value)}
        >
          <FontAwesomeIcon icon={showPassword ? faEyeSlash : faEye} />
        </button>
      </div>
      {mode === "register" && (
        <p className="text-muted m-0 text-sm">Ít nhất 12 ký tự; tối đa 72 byte UTF-8.</p>
      )}
      <AnimatePresence mode="wait">
        {error && (
          <motion.p
            className="text-danger bg-danger-soft m-0 rounded-md px-3 py-2 font-semibold"
            role="alert"
            initial={{ opacity: 0, height: 0 }}
            animate={{ opacity: 1, height: "auto" }}
            exit={{ opacity: 0, height: 0 }}
          >
            {error}
          </motion.p>
        )}
      </AnimatePresence>
      <motion.button
        className="bg-brand focus-visible:ring-brand-soft mt-2 cursor-pointer rounded-md px-4 py-3 py-3.5 font-semibold text-white transition focus-visible:outline-none focus-visible:ring-4 hover:enabled:brightness-95 active:enabled:brightness-90 disabled:cursor-not-allowed disabled:opacity-60"
        type="submit"
        disabled={busy}
        whileHover={busy ? undefined : { scale: 1.015 }}
        whileTap={busy ? undefined : { scale: 0.98 }}
      >
        {busy ? "Đang xử lý…" : mode === "login" ? "Đăng nhập" : "Tạo tài khoản"}
      </motion.button>
      <div className="text-muted flex items-center gap-3 text-sm">
        <span className="bg-line h-px flex-1" />
        hoặc
        <span className="bg-line h-px flex-1" />
      </div>
      <GoogleSignInButton onSuccess={onSuccess} onError={setError} />
      {mode === "login" && (
        <a
          className="text-brand hover:bg-brand-soft active:bg-brand/10 focus-visible:ring-brand-soft cursor-pointer justify-self-center rounded-md px-2 py-1 underline underline-offset-4 transition focus-visible:outline-none focus-visible:ring-4"
          href="/verify-email"
        >
          Cần xác minh email? Yêu cầu gửi lại
        </a>
      )}
      <button
        className="text-brand hover:bg-brand-soft active:bg-brand/10 focus-visible:ring-brand-soft cursor-pointer rounded-md bg-transparent px-4 py-3 font-semibold underline underline-offset-4 transition focus-visible:outline-none focus-visible:ring-4"
        type="button"
        onClick={onSwitch}
      >
        {mode === "login" ? "Chưa có tài khoản? Đăng ký" : "Đã có tài khoản? Đăng nhập"}
      </button>
    </motion.form>
  );
}
