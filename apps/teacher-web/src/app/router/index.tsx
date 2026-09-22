import {
  AuthorizationCallback,
  AuthProvider,
  CentralAuthRedirect,
  hasPermission,
  hasPortalAccess,
  useAuthSession,
} from "@teachmate/auth/react";
import { motion } from "framer-motion";
import { BrowserRouter, Route, Routes } from "react-router-dom";
import { TeacherLayout } from "../layouts/TeacherLayout";

function Dashboard() {
  return (
    <motion.section initial={{ opacity: 0, y: 18 }} animate={{ opacity: 1, y: 0 }}>
      <p className="text-brand font-semibold uppercase tracking-[.12em]">Cần chú ý hôm nay</p>
      <h1 className="my-2.5 max-w-3xl text-4xl font-extrabold leading-none md:text-6xl">
        Không gian làm việc của giáo viên
      </h1>
      <p className="text-muted max-w-2xl text-lg">
        Quản lý lớp học, ngân hàng câu hỏi, bài đánh giá và tiến độ học tập.
      </p>
      <div className="mt-12 grid gap-5 md:grid-cols-3">
        {[
          ["4", "Lớp đang giảng dạy"],
          ["12", "Bài cần chấm"],
          ["3", "Cảnh báo học tập"],
        ].map(([value, label], index) => (
          <motion.article
            className="border-line bg-paper grid gap-2 rounded-md border p-6"
            key={label}
            initial={{ opacity: 0, y: 16 }}
            animate={{ opacity: 1, y: 0 }}
            transition={{ delay: index * 0.08 }}
            whileHover={{ y: -4 }}
          >
            <strong className="text-brand text-4xl">{value}</strong>
            <span className="text-muted">{label}</span>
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
          <Route
            path="/login"
            element={<CentralAuthRedirect authUrl={authWebUrl} path="login" />}
          />
          <Route
            path="/register"
            element={<CentralAuthRedirect authUrl={authWebUrl} path="register" />}
          />
          <Route path="/auth/callback" element={<AuthorizationCallback />} />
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
  return session &&
    hasPortalAccess(session, "TEACHER") &&
    hasPermission(session, "CLASSROOM_READ") ? (
    <TeacherLayout />
  ) : (
    <CentralAuthRedirect authUrl={authWebUrl} path="login" />
  );
}

const authWebUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
