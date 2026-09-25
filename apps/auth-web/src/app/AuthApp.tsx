import { AuthForm } from "@teachmate/auth/form";
import {
  requestPortalRedirect,
  type LoginSession,
  type Portal,
  type Workspace,
} from "@teachmate/auth";
import { AuthProvider, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import { useEffect, useMemo, useRef, useState } from "react";
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from "react-router-dom";

const apiUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

const portals: Record<Portal, { name: string; description: string; callback: string }> = {
  EDUCATOR: {
    name: "ExamTwin Educator",
    description: "Dạy học, quản lý lớp và đánh giá",
    callback: import.meta.env.VITE_EDUCATOR_CALLBACK ?? "http://localhost:5173/auth/callback",
  },
  STUDENT: {
    name: "ExamTwin Student",
    description: "Học tập và làm bài đánh giá",
    callback: import.meta.env.VITE_STUDENT_CALLBACK ?? "http://localhost:5174/auth/callback",
  },
  PARENT: {
    name: "ExamTwin Parent",
    description: "Theo dõi hành trình học tập của con",
    callback: import.meta.env.VITE_PARENT_CALLBACK ?? "http://localhost:5175/auth/callback",
  },
  ADMIN: {
    name: "ExamTwin Console",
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
          <Route path="/choose-portal" element={<PortalChooser />} />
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
  const session = useAuthSession()?.session;
  if (session) return <Navigate to="/choose-portal" replace />;
  return (
    <main className="bg-app text-ink grid min-h-screen items-center gap-10 p-6 lg:grid-cols-[1fr_440px] lg:p-20">
      <motion.section initial={{ opacity: 0, y: 16 }} animate={{ opacity: 1, y: 0 }}>
        <div className="flex items-center gap-3">
          <span className="twin-signal" />
          <strong>ExamTwin Identity</strong>
        </div>
        <h1 className="my-6 max-w-3xl text-5xl font-extrabold leading-none md:text-7xl">
          Một tài khoản. Mọi hành trình học tập.
        </h1>
        <p className="text-muted max-w-2xl text-xl leading-relaxed">
          Đăng nhập một lần để tiếp tục đến không gian phù hợp với vai trò của bạn.
        </p>
      </motion.section>
      <section className="border-line bg-paper rounded-lg border p-7 shadow-[var(--surface-shadow)]">
        <h2 className="mb-5 text-3xl font-bold">
          {mode === "login" ? "Đăng nhập ExamTwin" : "Tạo tài khoản ExamTwin"}
        </h2>
        {mode === "register" && (
          <div className="mb-6 grid gap-2" aria-label="Mục đích sử dụng">
            {(["TEACHER", "STUDENT", "PARENT"] as const).map((value) => (
              <button
                key={value}
                type="button"
                onClick={() => setIntent(value)}
                className={`border-line rounded-md border p-3 text-left transition ${intent === value ? "bg-brand-soft text-brand border-brand" : "bg-paper"}`}
              >
                {value === "TEACHER"
                  ? "Dạy học và đánh giá"
                  : value === "STUDENT"
                    ? "Học tập"
                    : "Theo dõi việc học của con"}
              </button>
            ))}
          </div>
        )}
        <AuthForm
          mode={mode}
          onSuccess={() => navigate("/choose-portal")}
          onSwitch={() => navigate(mode === "login" ? "/register" : "/login")}
        />
      </section>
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
        <span className="text-brand font-semibold">ExamTwin Identity</span>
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
          Đăng xuất hoàn toàn khỏi ExamTwin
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
        <p className="text-muted mt-2">ExamTwin đang đóng phiên trên tất cả không gian làm việc.</p>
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
