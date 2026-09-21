import { AnimatePresence, motion } from "framer-motion";
import { FontAwesomeIcon } from "@fortawesome/react-fontawesome";
import { faEye, faEyeSlash } from "@fortawesome/free-solid-svg-icons";
import { useState, type SubmitEvent } from "react";
import { useAuthSession } from "./AuthContext";
import type { AuthMode } from "./index";
import { GoogleSignInButton } from "./GoogleSignInButton";

export function AuthForm({
  mode,
  onSuccess,
  onSwitch,
}: {
  mode: AuthMode;
  onSuccess: () => void;
  onSwitch: () => void;
}) {
  const auth = useAuthSession();
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [showPassword, setShowPassword] = useState(false);

  async function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!auth || busy) return;
    setBusy(true);
    setError("");
    try {
      await auth.authenticate(mode, email, password);
      onSuccess();
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Đã xảy ra lỗi. Vui lòng thử lại.");
    } finally {
      setBusy(false);
    }
  }

  return (
    <motion.form
      className="grid gap-3"
      initial={{ opacity: 0, y: 12 }}
      animate={{ opacity: 1, y: 0 }}
      transition={{ duration: 0.35, ease: "easeOut" }}
      onSubmit={submit}
    >
      <label className="font-bold" htmlFor="auth-email">
        Email
      </label>
      <input
        className="w-full rounded-xl border border-slate-300 px-4 py-3 font-[inherit] outline-none transition focus:border-blue-500 focus:ring-4 focus:ring-blue-100"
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
          className="w-full rounded-2xl border border-white/60 bg-white/75 px-4 py-3.5 pr-12 font-[inherit] shadow-sm outline-none backdrop-blur-xl transition focus:border-blue-500 focus:ring-4 focus:ring-blue-100"
          id="auth-password"
          type={showPassword ? "text" : "password"}
          autoComplete={mode === "login" ? "current-password" : "new-password"}
          required
          minLength={mode === "register" ? 12 : undefined}
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
        <button
          className="absolute inset-y-0 right-0 px-4 text-slate-500 transition hover:text-blue-600"
          type="button"
          aria-label={showPassword ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
          onClick={() => setShowPassword((value) => !value)}
        >
          <FontAwesomeIcon icon={showPassword ? faEyeSlash : faEye} />
        </button>
      </div>
      {mode === "register" && (
        <p className="m-0 text-sm text-slate-500">Ít nhất 12 ký tự; tối đa 72 byte UTF-8.</p>
      )}
      <AnimatePresence mode="wait">
        {error && (
          <motion.p
            className="m-0 rounded-lg bg-red-50 px-3 py-2 font-semibold text-red-700"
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
        className="mt-2 cursor-pointer rounded-xl bg-[var(--auth-accent,#2563eb)] px-4 py-3.5 font-bold text-white disabled:cursor-wait disabled:opacity-60"
        type="submit"
        disabled={busy}
        whileHover={busy ? undefined : { scale: 1.015 }}
        whileTap={busy ? undefined : { scale: 0.98 }}
      >
        {busy ? "Đang xử lý…" : mode === "login" ? "Đăng nhập" : "Tạo tài khoản"}
      </motion.button>
      <div className="flex items-center gap-3 text-sm text-slate-400">
        <span className="h-px flex-1 bg-slate-200" />
        hoặc
        <span className="h-px flex-1 bg-slate-200" />
      </div>
      <GoogleSignInButton onSuccess={onSuccess} onError={setError} />
      <button
        className="cursor-pointer rounded-xl bg-transparent px-4 py-3 font-bold text-[var(--auth-accent,#2563eb)]"
        type="button"
        onClick={onSwitch}
      >
        {mode === "login" ? "Chưa có tài khoản? Đăng ký" : "Đã có tài khoản? Đăng nhập"}
      </button>
    </motion.form>
  );
}
