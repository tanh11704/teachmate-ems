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
          className="text-muted hover:text-brand absolute inset-y-0 right-0 px-4 transition"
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
        className="bg-brand mt-2 cursor-pointer rounded-md px-4 py-3.5 font-semibold text-white disabled:cursor-wait disabled:opacity-60"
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
      <button
        className="text-brand cursor-pointer rounded-md bg-transparent px-4 py-3 font-semibold"
        type="button"
        onClick={onSwitch}
      >
        {mode === "login" ? "Chưa có tài khoản? Đăng ký" : "Đã có tài khoản? Đăng nhập"}
      </button>
    </motion.form>
  );
}
