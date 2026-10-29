import {
  AuthorizationCallback,
  AuthProvider,
  CentralAuthRedirect,
  hasPermission,
  hasPortalAccess,
  useAuthSession,
} from "@teachmate/auth/react";
import { useEffect } from "react";
import { pendingJoinCodeKey } from "../../features/classrooms/invitation";
import { motion } from "framer-motion";
import { BrowserRouter, Link, Route, Routes } from "react-router-dom";
import { GuardianLinks } from "../../features/guardian-links/GuardianLinks";
import { StudentClassrooms } from "../../features/classrooms/StudentClassrooms";
import { StudentLayout } from "../layouts/StudentLayout";

function Dashboard() {
  return (
    <motion.section
      className="border-line bg-paper max-w-3xl rounded-lg border p-8 text-center shadow-[var(--surface-shadow)] md:p-16"
      initial={{ opacity: 0, scale: 0.96 }}
      animate={{ opacity: 1, scale: 1 }}
    >
      <Link className="text-brand mb-5 block font-semibold" to="/classrooms">
        Tham gia lớp học →
      </Link>
      <Link className="action-link text-brand mb-5 block" to="/guardians">
        Liên kết phụ huynh →
      </Link>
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
          <Route
            path="/login"
            element={<CentralAuthRedirect authUrl={authWebUrl} path="login" />}
          />
          <Route
            path="/register"
            element={<CentralAuthRedirect authUrl={authWebUrl} path="register" />}
          />
          <Route path="/auth/callback" element={<StudentAuthorizationCallback />} />
          <Route element={<ProtectedLayout />}>
            <Route index element={<Dashboard />} />
            <Route path="guardians" element={<GuardianLinks />} />
            <Route path="classrooms" element={<StudentClassrooms />} />
          </Route>
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}

function ProtectedLayout() {
  const session = useAuthSession()?.session;
  return session &&
    hasPortalAccess(session, "STUDENT") &&
    hasPermission(session, "OWN_PROGRESS_READ") ? (
    <StudentLayout />
  ) : (
    <StudentSignInRedirect />
  );
}

const authWebUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";

function StudentSignInRedirect() {
  useEffect(() => {
    const code = new URLSearchParams(window.location.search).get("code");
    if (window.location.pathname === "/classrooms" && code && /^[A-Za-z2-9]{8}$/.test(code)) {
      window.sessionStorage.setItem(pendingJoinCodeKey, code);
    }
    window.location.replace(`${authWebUrl}/login`);
  }, []);
  return <p className="p-8">Đang chuyển đến ExamTwin Identity…</p>;
}

function StudentAuthorizationCallback() {
  const pending = window.sessionStorage.getItem(pendingJoinCodeKey);
  const redirectTo =
    pending && /^[A-Za-z2-9]{8}$/.test(pending)
      ? `/classrooms?code=${encodeURIComponent(pending)}`
      : "/";
  return <AuthorizationCallback redirectTo={redirectTo} />;
}
