import { AuthForm } from "@teachmate/auth/form";
import { AuthProvider, hasPortalAccess, useAuthSession } from "@teachmate/auth/react";
import { motion } from "framer-motion";
import { BrowserRouter, Navigate, Route, Routes, useNavigate } from "react-router-dom";
import { StudentLayout } from "../layouts/StudentLayout";

function Dashboard() {
  return (
    <motion.section
      className="border-line bg-paper max-w-3xl rounded-lg border p-8 text-center shadow-[var(--surface-shadow)] md:p-16"
      initial={{ opacity: 0, scale: 0.96 }}
      animate={{ opacity: 1, scale: 1 }}
    >
      <span className="text-growth font-semibold">Chào buổi sáng</span>
      <h1 className="my-4 text-4xl font-black leading-none md:text-7xl">
        Sẵn sàng chinh phục bài học hôm nay?
      </h1>
      <p className="text-muted text-lg">Bạn có 2 bài tập đang chờ và một chuỗi học tập 7 ngày.</p>
      <motion.button
        className="bg-brand mt-5 cursor-pointer rounded-md px-7 py-4 font-semibold text-white"
        whileHover={{ scale: 1.02 }}
        whileTap={{ scale: 0.98 }}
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
  return session && hasPortalAccess(session, "STUDENT") ? (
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
    <div className="bg-app text-ink grid min-h-screen items-center gap-8 p-6 md:grid-cols-[1fr_minmax(320px,440px)] md:p-16 lg:gap-20 lg:p-24">
      <motion.div
        initial={{ opacity: 0, y: 16 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.26, ease: "easeOut" }}
      >
        <span className="text-brand font-semibold tracking-wider">ExamTwin • Student</span>
        <h1 className="my-5 max-w-3xl text-5xl font-black leading-none md:text-7xl">
          Mỗi ngày một bước tiến.
        </h1>
        <p className="text-muted max-w-xl text-xl leading-relaxed">
          Khám phá bài tập và nhìn thấy điều mình đã học được.
        </p>
      </motion.div>
      <motion.div
        className="border-line bg-paper text-ink rounded-lg border p-6 shadow-[var(--surface-shadow)] md:p-9"
        initial={{ opacity: 0, y: 40 }}
        animate={{ opacity: 1, y: 0 }}
        transition={{ duration: 0.22, ease: "easeOut" }}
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
