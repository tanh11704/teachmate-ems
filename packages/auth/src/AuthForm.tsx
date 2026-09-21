import { AnimatePresence, motion } from "framer-motion";
import { useState, type FormEvent } from "react";
import { useAuthSession } from "./AuthProvider";
import type { AuthMode } from "./index";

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

  async function submit(event: FormEvent<HTMLFormElement>) {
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
      <input
        className="w-full rounded-xl border border-slate-300 px-4 py-3 font-[inherit] outline-none transition focus:border-blue-500 focus:ring-4 focus:ring-blue-100"
        id="auth-password"
        type="password"
        autoComplete={mode === "login" ? "current-password" : "new-password"}
        required
        minLength={mode === "register" ? 12 : undefined}
        value={password}
        onChange={(event) => setPassword(event.target.value)}
      />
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
