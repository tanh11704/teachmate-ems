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
import { ParentLayout } from "../layouts/ParentLayout";

function Dashboard() {
  return (
    <motion.section
      className="max-w-3xl"
      initial={{ opacity: 0, y: 18 }}
      animate={{ opacity: 1, y: 0 }}
    >
      <span className="text-brand font-semibold uppercase tracking-[.1em]">Báo cáo tuần này</span>
      <h1 className="my-3.5 font-serif text-5xl font-medium leading-none md:text-7xl">
        An đang tiến bộ đều
      </h1>
      <p className="text-muted max-w-2xl text-xl leading-relaxed">
        Con đã hoàn thành 86% bài tập và cải thiện rõ nhất ở môn Toán.
      </p>
      <motion.div
        className="border-line bg-paper mt-10 grid grid-cols-[1fr_auto] gap-4 overflow-hidden rounded-xl border p-6"
        whileHover={{ y: -3 }}
      >
        <span>Tiến độ học tập</span>
        <strong className="text-growth text-3xl">86%</strong>
        <i className="col-span-full h-2 rounded-full bg-[linear-gradient(90deg,var(--twin-aqua)_86%,var(--brand-soft)_86%)]" />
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
    hasPortalAccess(session, "PARENT") &&
    hasPermission(session, "CHILD_PROGRESS_READ") ? (
    <ParentLayout />
  ) : (
    <CentralAuthRedirect authUrl={authWebUrl} path="login" />
  );
}

const authWebUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";
