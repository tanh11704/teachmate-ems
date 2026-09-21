import { AuthForm } from "@teachmate/auth/form";
import { AuthProvider, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import type { CSSProperties } from "react";
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from "react-router-dom";
import { StudentLayout } from "../layouts/StudentLayout";

function Dashboard() {
  return (
    <motion.section
      className="max-w-3xl rounded-3xl border-2 border-white bg-white/90 p-8 text-center shadow-2xl shadow-violet-700/15 md:p-16"
      initial={{ opacity: 0, scale: 0.96 }}
      animate={{ opacity: 1, scale: 1 }}
    >
      <span className="font-extrabold text-violet-600">Chào buổi sáng 👋</span>
      <h1 className="my-4 text-4xl font-black leading-none md:text-7xl">
        Sẵn sàng chinh phục bài học hôm nay?
      </h1>
      <p className="text-lg text-slate-500">
        Bạn có 2 bài tập đang chờ và một chuỗi học tập 7 ngày.
      </p>
      <motion.button
        className="mt-5 cursor-pointer rounded-full bg-violet-600 px-7 py-4 font-extrabold text-white"
        whileHover={{ scale: 1.05 }}
        whileTap={{ scale: 0.96 }}
      >
        Bắt đầu học
      </motion.button>
    </motion.section>
  );
}

export function AppRouter() {
  return (
    <AuthProvider
      baseUrl={import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080"}
      googleClientId={import.meta.env.VITE_GOOGLE_CLIENT_ID}
      workspace="STUDENT"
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
  return session?.user.workspace === "STUDENT" ? (
    <StudentLayout />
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
      className="grid min-h-screen items-center gap-8 bg-violet-100 bg-[radial-gradient(circle_at_15%_20%,#fef3c7,transparent_42%)] p-6 text-indigo-950 md:grid-cols-[1fr_minmax(320px,440px)] md:p-16 lg:gap-20 lg:p-24"
      style={{ "--auth-accent": "#7c3aed" } as CSSProperties}
    >
      <motion.div
        initial={{ opacity: 0, rotate: -3, y: 24 }}
        animate={{ opacity: 1, rotate: -1, y: 0 }}
        transition={{ type: "spring", stiffness: 90 }}
      >
        <span className="font-black tracking-wider text-violet-600">TeachMate • Student</span>
        <h1 className="my-5 max-w-3xl text-5xl font-black leading-none md:text-7xl">
          Mỗi ngày một bước tiến.
        </h1>
        <p className="max-w-xl text-xl leading-relaxed text-indigo-800/70">
          Khám phá bài tập và nhìn thấy điều mình đã học được.
        </p>
      </motion.div>
      <motion.div
        className="rounded-[2rem] border-4 border-violet-400 bg-white p-6 text-slate-900 shadow-[14px_14px_0_#7c3aed33] md:p-9"
        initial={{ opacity: 0, y: 40 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ type: "spring", damping: 18 }}
      >
        <h2 className="mb-6 text-3xl font-black">
          {mode === "login" ? "Vào lớp học nào!" : "Tạo tài khoản học tập"}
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
