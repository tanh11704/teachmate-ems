import { AuthForm } from "@teachmate/auth/form";
import { AuthProvider, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import type { CSSProperties } from "react";
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from "react-router-dom";
import { TeacherLayout } from "../layouts/TeacherLayout";

function Dashboard() {
  return (
    <motion.section initial={{ opacity: 0, y: 18 }} animate={{ opacity: 1, y: 0 }}>
      <p className="font-bold uppercase tracking-[.12em] text-blue-600">Tổng quan hôm nay</p>
      <h1 className="my-2.5 max-w-3xl text-4xl font-extrabold leading-none md:text-6xl">
        Không gian làm việc của giáo viên
      </h1>
      <p className="max-w-2xl text-lg text-slate-500">
        Quản lý lớp học, ngân hàng câu hỏi, bài đánh giá và tiến độ học tập.
      </p>
      <div className="mt-12 grid gap-5 md:grid-cols-3">
        {[
          ["4", "Lớp đang giảng dạy"],
          ["12", "Bài cần chấm"],
          ["3", "Cảnh báo học tập"],
        ].map(([value, label], index) => (
          <motion.article
            className="grid gap-2 rounded-xl border border-slate-200 bg-white p-6"
            key={label}
            initial={{ opacity: 0, y: 16 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: index * 0.08 }}
            whileHover={{ y: -4 }}
          >
            <strong className="text-4xl text-blue-700">{value}</strong>
            <span className="text-slate-500">{label}</span>
          </motion.article>
        ))}
      </div>
    </motion.section>
  );
}

export function AppRouter() {
  return (
    <AuthProvider
      baseUrl={import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080"}
      googleClientId={import.meta.env.VITE_GOOGLE_CLIENT_ID}
      workspace="TEACHER"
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
  return session?.user.workspace === "TEACHER" ? (
    <TeacherLayout />
  ) : (
    <Navigate to="/login" replace />
  );
}

function AuthPage({ mode }: { mode: "login" | "register" }) {
  const navigate = useNavigate();
  const session = useAuthSession()?.session;
  if (session) return <Navigate to="/" replace />;
  return (
    <div
      className="grid min-h-screen items-center gap-8 bg-gradient-to-br from-blue-950 via-blue-900 to-blue-600 p-6 text-white md:grid-cols-[1fr_minmax(320px,440px)] md:p-16 lg:gap-20 lg:p-24"
      style={{ "--auth-accent": "#1d4ed8" } as CSSProperties}
    >
      <motion.div
        initial={{ opacity: 0, x: -28 }}
        animate={{ opacity: 1, x: 0 }}
        transition={{ duration: 0.55 }}
      >
        <span className="font-extrabold uppercase tracking-[.12em] text-blue-300">
          TeachMate • Teacher
        </span>
        <h1 className="my-5 max-w-3xl text-5xl font-extrabold leading-none md:text-7xl">
          Không gian dạy học của bạn.
        </h1>
        <p className="max-w-xl text-xl leading-relaxed text-blue-100">
          Tổ chức lớp, tạo bài đánh giá và theo dõi tiến bộ của học viên.
        </p>
      </motion.div>
      <motion.div
        className="rounded-3xl bg-white p-6 text-slate-900 shadow-2xl md:p-9"
        initial={{ opacity: 0, scale: 0.96, x: 24 }}
        animate={{ opacity: 1, scale: 1, x: 0 }}
        transition={{ duration: 0.45 }}
      >
        <h2 className="mb-6 text-3xl font-bold">
          {mode === "login" ? "Chào mừng trở lại" : "Bắt đầu giảng dạy"}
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
