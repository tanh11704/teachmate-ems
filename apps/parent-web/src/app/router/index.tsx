import { AuthForm } from "@teachmate/auth/form";
import { AuthProvider, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import type { CSSProperties } from "react";
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from "react-router-dom";
import { ParentLayout } from "../layouts/ParentLayout";

function Dashboard() {
  return (
    <motion.section
      className="max-w-3xl"
      initial={{ opacity: 0, y: 18 }}
      animate={{ opacity: 1, y: 0 }}
    >
      <span className="font-extrabold uppercase tracking-[.1em] text-emerald-600">
        Báo cáo tuần này
      </span>
      <h1 className="my-3.5 font-serif text-5xl font-medium leading-none md:text-7xl">
        An đang tiến bộ đều
      </h1>
      <p className="max-w-2xl text-xl leading-relaxed text-emerald-900/70">
        Con đã hoàn thành 86% bài tập và cải thiện rõ nhất ở môn Toán.
      </p>
      <motion.div
        className="mt-10 grid grid-cols-[1fr_auto] gap-4 overflow-hidden rounded-2xl border border-emerald-100 bg-white p-6"
        whileHover={{ y: -3 }}
      >
        <span>Tiến độ học tập</span>
        <strong className="text-3xl text-emerald-700">86%</strong>
        <i className="col-span-full h-2 rounded-full bg-[linear-gradient(90deg,#10b981_86%,#d1fae5_86%)]" />
      </motion.div>
    </motion.section>
  );
}

export function AppRouter() {
  return (
    <AuthProvider
      baseUrl={import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080"}
      googleClientId={import.meta.env.VITE_GOOGLE_CLIENT_ID}
      workspace="PARENT"
    >
      <BrowserRouter>
        <Routes>
          <Route path="/login" element={<AuthPage mode="login" />} />
          <Route path="/register" element={<AuthPage mode="register" />} />
          <Route element={<ProtectedLayout />}>
            <Route index element={<Dashboard />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}

function ProtectedLayout() {
  const session = useAuthSession()?.session;
  return session?.user.workspace === "PARENT" ? <ParentLayout /> : <Navigate to="/login" replace />;
}

function AuthPage({ mode }: { mode: "login" | "register" }) {
  const navigate = useNavigate();
  const session = useAuthSession()?.session;
  if (session) return <Navigate to="/" replace />;
  return (
    <div
      className="grid min-h-screen items-center gap-8 bg-gradient-to-br from-teal-50 to-yellow-50 p-6 text-emerald-950 md:grid-cols-[1fr_minmax(320px,440px)] md:p-16 lg:gap-20 lg:p-24"
      style={{ "--auth-accent": "#0f766e" } as CSSProperties}
    >
      <motion.div
        initial={{ opacity: 0, x: -20 }}
        animate={{ opacity: 1, x: 0 }}
        transition={{ duration: 0.6 }}
      >
        <span className="font-bold tracking-wider text-teal-700">TeachMate • Family</span>
        <h1 className="my-5 max-w-3xl font-serif text-5xl font-medium leading-none md:text-7xl">
          Cùng con lớn lên mỗi ngày.
        </h1>
        <p className="max-w-xl text-xl leading-relaxed text-slate-600">
          Theo dõi hành trình học tập và đồng hành đúng lúc.
        </p>
      </motion.div>
      <motion.div
        className="rounded-3xl border border-teal-100 bg-white p-6 text-slate-900 shadow-2xl shadow-teal-900/10 md:p-9"
        initial={{ opacity: 0, x: 24 }}
        animate={{ opacity: 1, x: 0 }}
        transition={{ duration: 0.5 }}
      >
        <h2 className="mb-6 text-3xl font-bold">
          {mode === "login" ? "Chào mừng gia đình" : "Tạo tài khoản phụ huynh"}
        </h2>
        <AuthForm
          mode={mode}
          onSuccess={() => navigate("/")}
          onSwitch={() => navigate(mode === "login" ? "/register" : "/login")}
        />
      </motion.div>
    </div>
  );
}
