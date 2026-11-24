import { EmailVerificationPage } from "../features/email-verification/EmailVerificationPage";
import { AuthForm } from "@teachmate/auth/form";
import {
  acceptWorkspaceInvitation,
  requestPortalRedirect,
  type LoginSession,
  type Portal,
  type Workspace,
} from "@teachmate/auth";
import { AuthProvider, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import { useEffect, useMemo, useRef, useState, type SyntheticEvent } from "react";
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from "react-router-dom";

const apiUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const pendingInvitationKey = "examtwin.pending-invitation";

const portals: Record<Portal, { name: string; description: string; callback: string }> = {
  EDUCATOR: {
    name: "TeachMate Educator",
    description: "Dạy học, quản lý lớp và đánh giá",
    callback: import.meta.env.VITE_EDUCATOR_CALLBACK ?? "http://localhost:5173/auth/callback",
  },
  STUDENT: {
    name: "TeachMate Student",
    description: "Học tập và làm bài đánh giá",
    callback: import.meta.env.VITE_STUDENT_CALLBACK ?? "http://localhost:5174/auth/callback",
  },
  PARENT: {
    name: "TeachMate Parent",
    description: "Theo dõi hành trình học tập của con",
    callback: import.meta.env.VITE_PARENT_CALLBACK ?? "http://localhost:5175/auth/callback",
  },
  ADMIN: {
    name: "TeachMate Console",
    description: "Quản trị và vận hành hệ thống",
    callback: import.meta.env.VITE_ADMIN_CALLBACK ?? "http://localhost:5177/auth/callback",
  },
};

export function AuthApp() {
  const [intent, setIntent] = useState<Workspace>("TEACHER");
  return (
    <AuthProvider
      baseUrl={apiUrl}
      googleClientId={import.meta.env.VITE_GOOGLE_CLIENT_ID}
      workspace={intent}
      enforcePortalAccess={false}
      restoreWithoutHint
    >
      <BrowserRouter>
        <Routes>
          <Route
            path="/login"
            element={<IdentityPage mode="login" intent={intent} setIntent={setIntent} />}
          />
          <Route
            path="/register"
            element={<IdentityPage mode="register" intent={intent} setIntent={setIntent} />}
          />
          <Route path="/verify-email" element={<EmailVerificationPage />} />
          <Route path="/choose-portal" element={<PortalChooser />} />
          <Route path="/invitations/accept" element={<InvitationAcceptPage />} />
          <Route path="/logout" element={<LogoutPage />} />
          <Route path="*" element={<Navigate to="/login" replace />} />
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}

function IdentityPage({
  mode,
  intent,
  setIntent,
}: {
  mode: "login" | "register";
  intent: Workspace;
  setIntent: (value: Workspace) => void;
}) {
  const navigate = useNavigate();
  const [registered, setRegistered] = useState(false);
  const session = useAuthSession()?.session;
  if (session) return <Navigate to="/choose-portal" replace />;
  return (
    <main className="bg-app text-ink grid min-h-screen items-center gap-10 p-6 lg:grid-cols-[1fr_440px] lg:px-20 lg:py-10">
      <motion.section initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
        <div className="flex items-center gap-3">
          <span className="twin-signal" />
          <strong>TeachMate Identity</strong>
        </div>
        <h1 className="my-6 max-w-3xl text-5xl font-extrabold leading-none md:text-7xl">
          Một tài khoản. Mọi hành trình học tập.
        </h1>
        <p className="text-muted max-w-2xl text-xl leading-relaxed">
          Đăng nhập một lần để tiếp tục đến không gian phù hợp với vai trò của bạn.
        </p>
        <motion.img
          src="/auth-scene.webp"
          alt=""
          aria-hidden="true"
          width={1100}
          height={825}
          initial={{ opacity: 0, y: 24 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: 0.15, duration: 0.5 }}
          className="pointer-events-none mt-8 hidden max-h-[42vh] w-auto max-w-full select-none lg:block"
        />
      </motion.section>
      <section className="border-line bg-paper rounded-lg border p-7 shadow-[var(--surface-shadow)]">
        <h2 className="mb-5 text-3xl font-bold">
          {mode === "login"
            ? "Đăng nhập TeachMate"
            : registered
              ? "Kiểm tra email"
              : "Tạo tài khoản TeachMate"}
        </h2>
        {mode === "register" && !registered && (
          <div className="mb-5" aria-label="Mục đích sử dụng">
            <div className="grid grid-cols-3 gap-2">
              {(["TEACHER", "STUDENT", "PARENT"] as const).map((value) => (
                <button
                  key={value}
                  type="button"
                  aria-pressed={intent === value}
                  onClick={() => setIntent(value)}
                  className={`border-line hover:bg-brand-soft active:bg-brand/10 focus-visible:ring-brand-soft cursor-pointer rounded-md border px-2 py-2.5 text-center text-sm font-medium transition focus-visible:outline-none focus-visible:ring-4 ${intent === value ? "bg-brand-soft text-brand border-brand" : "bg-paper"}`}
                >
                  {value === "TEACHER"
                    ? "Giáo viên"
                    : value === "STUDENT"
                      ? "Học sinh"
                      : "Phụ huynh"}
                </button>
              ))}
            </div>
            <p className="text-muted mt-2 min-h-10 text-sm leading-5">
              {intent === "TEACHER"
                ? "Dạy học và đánh giá: tạo đề, quản lý lớp và theo dõi kết quả học sinh."
                : intent === "STUDENT"
                  ? "Học tập: sau khi đăng ký, bạn sẽ nhập mã lớp do giáo viên cung cấp."
                  : "Theo dõi việc học của con: sau khi đăng ký, bạn sẽ được hướng dẫn liên kết tài khoản của con."}
            </p>
          </div>
        )}
        <AuthForm
          mode={mode}
          switchHref={mode === "login" ? "/register" : "/login"}
          onRegistered={() => setRegistered(true)}
          onSuccess={() => {
            const pending = window.sessionStorage.getItem(pendingInvitationKey);
            navigate(
              pending
                ? `/invitations/accept?secret=${encodeURIComponent(pending)}`
                : "/choose-portal",
            );
          }}
          onSwitch={() => {
            setRegistered(false);
            navigate(mode === "login" ? "/register" : "/login");
          }}
        />
      </section>
    </main>
  );
}

function InvitationAcceptPage() {
  const auth = useAuthSession();
  const navigate = useNavigate();
  const fromUrl =
    new URLSearchParams(window.location.search).get("token") ??
    new URLSearchParams(window.location.search).get("secret") ??
    "";
  const [secret, setSecret] = useState(
    fromUrl || window.sessionStorage.getItem(pendingInvitationKey) || "",
  );
  const [accepting, setAccepting] = useState(false);
  const [accepted, setAccepted] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (secret) window.sessionStorage.setItem(pendingInvitationKey, secret);
  }, [secret]);

  async function accept(event: SyntheticEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!auth?.session) return;
    setAccepting(true);
    setError("");
    try {
      await acceptWorkspaceInvitation(apiUrl, auth.session.accessToken, secret);
      await auth.reloadSession();
      window.sessionStorage.removeItem(pendingInvitationKey);
      setAccepted(true);
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể chấp nhận lời mời.");
    } finally {
      setAccepting(false);
    }
  }

  if (!auth?.session) {
    return (
      <main className="bg-app text-ink grid min-h-screen place-items-center p-6">
        <section className="border-line bg-paper w-full max-w-lg rounded-2xl border p-8 shadow-sm">
          <span className="text-brand text-xs font-bold uppercase tracking-[.16em]">
            Workspace invitation
          </span>
          <h1 className="mt-3 text-3xl font-bold">Đăng nhập để nhận lời mời</h1>
          <p className="text-muted mt-3 leading-7">
            Hãy dùng đúng email đã nhận thư mời. TeachMate sẽ kiểm tra email trước khi thêm bạn vào
            workspace.
          </p>
          <div className="mt-7 grid gap-3 sm:grid-cols-2">
            <button
              className="bg-brand cursor-pointer rounded-xl px-5 py-3 font-semibold text-white"
              onClick={() => navigate("/login")}
              type="button"
            >
              Đăng nhập
            </button>
            <button
              className="border-line cursor-pointer rounded-xl border px-5 py-3 font-semibold"
              onClick={() => navigate("/register")}
              type="button"
            >
              Tạo tài khoản
            </button>
          </div>
        </section>
      </main>
    );
  }

  return (
    <main className="bg-app text-ink grid min-h-screen place-items-center p-6">
      <motion.section
        animate={{ opacity: 1, y: 0 }}
        className="border-line bg-paper w-full max-w-lg rounded-2xl border p-8 shadow-sm"
        initial={{ opacity: 0, y: 14 }}
      >
        <span className="twin-signal" aria-hidden="true" />
        {accepted ? (
          <>
            <p className="text-brand mt-6 text-xs font-bold uppercase tracking-[.16em]">Hoàn tất</p>
            <h1 className="mt-2 text-3xl font-bold">Bạn đã tham gia workspace</h1>
            <p className="text-muted mt-3">
              Vai trò mới đã được cập nhật cho {auth.session.user.email}.
            </p>
            <button
              className="bg-brand mt-7 w-full cursor-pointer rounded-xl px-5 py-3 font-semibold text-white"
              onClick={() => navigate("/choose-portal")}
              type="button"
            >
              Tiếp tục vào TeachMate
            </button>
          </>
        ) : (
          <form onSubmit={(event) => void accept(event)}>
            <p className="text-brand mt-6 text-xs font-bold uppercase tracking-[.16em]">
              Workspace invitation
            </p>
            <h1 className="mt-2 text-3xl font-bold">Chấp nhận lời mời</h1>
            <p className="text-muted mt-3">Đang đăng nhập bằng {auth.session.user.email}</p>
            <label className="mt-7 block text-sm font-semibold" htmlFor="invitation-secret">
              Mã lời mời
            </label>
            <input
              autoComplete="one-time-code"
              className="border-line focus:border-brand mt-2 w-full rounded-xl border bg-transparent px-4 py-3 font-mono tracking-wider outline-none"
              id="invitation-secret"
              maxLength={128}
              onChange={(event) => setSecret(event.target.value)}
              placeholder="ABCD-EFGH"
              required
              value={secret}
            />
            {error && (
              <p className="mt-5 rounded-xl border border-red-200 bg-red-50 p-4 text-sm text-red-700">
                {error}
              </p>
            )}
            <button
              className="bg-brand mt-7 w-full cursor-pointer rounded-xl px-5 py-3 font-semibold text-white disabled:cursor-wait disabled:opacity-60"
              disabled={accepting}
              type="submit"
            >
              {accepting ? "Đang xác nhận…" : "Chấp nhận lời mời"}
            </button>
          </form>
        )}
      </motion.section>
    </main>
  );
}

function PortalChooser() {
  const auth = useAuthSession();
  const session = auth?.session;
  const [error, setError] = useState("");
  const [opening, setOpening] = useState<Portal | null>(null);
  const available = useMemo(() => (session ? availablePortalTargets(session) : []), [session]);

  async function open(portal: Portal) {
    if (!session || opening) return;
    setOpening(portal);
    setError("");
    try {
      window.location.assign(
        await requestPortalRedirect(apiUrl, session.accessToken, portal, portals[portal].callback),
      );
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : "Không thể chuyển cổng.");
      setOpening(null);
    }
  }

  useEffect(() => {
    if (available.length === 1 && !opening) void open(available[0]);
  });

  if (!session) return <Navigate to="/login" replace />;
  return (
    <main className="bg-app text-ink grid min-h-screen place-items-center p-6">
      <section className="w-full max-w-2xl">
        <span className="text-brand font-semibold">TeachMate Identity</span>
        <h1 className="my-3 text-4xl font-extrabold">Bạn muốn tiếp tục ở đâu?</h1>
        <p className="text-muted mb-8">{session.user.email}</p>
        <div className="grid gap-3">
          {available.map((portal) => (
            <button
              className="border-line bg-paper hover:border-brand rounded-lg border p-5 text-left transition"
              disabled={Boolean(opening)}
              key={portal}
              onClick={() => void open(portal)}
            >
              <strong className="block text-lg">{portals[portal].name}</strong>
              <span className="text-muted">
                {opening === portal ? "Đang chuyển tiếp…" : portals[portal].description}
              </span>
            </button>
          ))}
        </div>
        {available.length === 0 && (
          <p className="text-danger">Tài khoản chưa có vai trò hoạt động.</p>
        )}
        {error && <p className="text-danger mt-4">{error}</p>}
        <button
          className="text-muted hover:text-ink mt-8 cursor-pointer border-0 bg-transparent text-sm font-semibold underline underline-offset-4"
          type="button"
          onClick={() =>
            void auth
              ?.logout()
              .then(() => window.location.assign("/login"))
              .catch(() => setError("Không thể đăng xuất. Vui lòng thử lại."))
          }
        >
          Đăng xuất hoàn toàn khỏi TeachMate
        </button>
      </section>
    </main>
  );
}

function LogoutPage() {
  const auth = useAuthSession();
  const navigate = useNavigate();
  const [error, setError] = useState("");
  const started = useRef(false);

  useEffect(() => {
    if (!auth || started.current) return;
    started.current = true;
    void auth
      .logout()
      .then(() => navigate("/login", { replace: true }))
      .catch(() => {
        setError("Không thể kết nối máy chủ. Vui lòng thử đăng xuất lại.");
      });
  }, [auth, navigate]);

  return (
    <main className="bg-app text-ink grid min-h-screen place-items-center p-6">
      <section className="border-line bg-paper w-full max-w-md rounded-2xl border p-8 text-center shadow-sm">
        <span className="twin-signal mx-auto" aria-hidden="true" />
        <h1 className="mt-6 text-2xl font-bold">Đang đăng xuất…</h1>
        <p className="text-muted mt-2">
          TeachMate đang đóng phiên trên tất cả không gian làm việc.
        </p>
        {error && <p className="text-danger mt-5">{error}</p>}
      </section>
    </main>
  );
}

function availablePortalTargets(session: LoginSession): Portal[] {
  const roles = new Set(session.user.memberships.flatMap((membership) => membership.roles));
  return [
    roles.has("ORG_OWNER") ||
    roles.has("ORG_MANAGER") ||
    roles.has("TEACHER") ||
    roles.has("REVIEWER")
      ? "EDUCATOR"
      : null,
    roles.has("STUDENT") ? "STUDENT" : null,
    roles.has("PARENT") ? "PARENT" : null,
    roles.has("SYSTEM_ADMIN") ? "ADMIN" : null,
  ].filter((portal): portal is Portal => portal !== null);
}
