import { NotificationPreferencesPage } from "../../features/notification-preferences/NotificationPreferencesPage";
import { ModerationDecisionsPage } from "../../features/moderation-decisions/ModerationDecisionsPage";
import {
  AuthorizationCallback,
  AuthProvider,
  CentralAuthRedirect,
  hasPermission,
  hasPortalAccess,
  useAuthSession,
} from "@teachmate/auth/react";
import { lazy, Suspense, useEffect } from "react";
import { AssignedAssessmentsPage } from "../../features/assigned-assessments/AssignedAssessmentsPage";
import { pendingJoinCodeKey } from "../../features/classrooms/invitation";
import {
  notificationReturnPath,
  rememberNotificationPath,
} from "../../features/notifications/returnPath";
import { NotificationPage } from "../../features/notifications/NotificationPage";
import { StudentHome } from "../../features/onboarding/StudentHome";
import { BrowserRouter, Route, Routes } from "react-router-dom";
import { GuardianLinks } from "../../features/guardian-links/GuardianLinks";
import { StudentClassrooms } from "../../features/classrooms/StudentClassrooms";
import { StudentLayout } from "../layouts/StudentLayout";

const AttemptReadyPage = lazy(() =>
  import("../../features/exam-session/AttemptReadyPage").then(({ AttemptReadyPage }) => ({
    default: AttemptReadyPage,
  })),
);

const AdaptivePracticePage = lazy(() =>
  import("../../features/practice/AdaptivePracticePage").then(({ AdaptivePracticePage }) => ({
    default: AdaptivePracticePage,
  })),
);

const AttemptResultPage = lazy(() =>
  import("../../features/results/AttemptResultPage").then(({ AttemptResultPage }) => ({
    default: AttemptResultPage,
  })),
);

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
            <Route path="notification-preferences" element={<NotificationPreferencesPage />} />
            <Route path="moderation-decisions" element={<ModerationDecisionsPage />} />
            <Route index element={<StudentHome />} />
            <Route path="notifications" element={<NotificationPage />} />
            <Route path="notifications/:id" element={<NotificationPage />} />
            <Route path="guardians" element={<GuardianLinks />} />
            <Route path="classrooms" element={<StudentClassrooms />} />
            <Route path="assessments" element={<AssignedAssessmentsPage />} />
            <Route
              path="practice"
              element={
                <Suspense
                  fallback={
                    <p role="status" className="text-muted w-full max-w-5xl self-start">
                      Đang tải luyện tập…
                    </p>
                  }
                >
                  <AdaptivePracticePage />
                </Suspense>
              }
            />
            <Route
              path="attempts/:attemptId/result"
              element={
                <Suspense
                  fallback={
                    <p role="status" className="text-muted w-full max-w-5xl self-start">
                      Đang tải kết quả…
                    </p>
                  }
                >
                  <AttemptResultPage />
                </Suspense>
              }
            />
            <Route
              path="attempts/:attemptId"
              element={
                <Suspense
                  fallback={
                    <p role="status" className="text-muted w-full max-w-5xl self-start">
                      Đang tải bài làm…
                    </p>
                  }
                >
                  <AttemptReadyPage />
                </Suspense>
              }
            />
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
    rememberNotificationPath(window.location.pathname);
    window.location.replace(`${authWebUrl}/login`);
  }, []);
  return <p className="p-8">Đang chuyển đến TeachMate Identity…</p>;
}

function StudentAuthorizationCallback() {
  const pending = window.sessionStorage.getItem(pendingJoinCodeKey);
  const redirectTo =
    pending && /^[A-Za-z2-9]{8}$/.test(pending)
      ? `/classrooms?code=${encodeURIComponent(pending)}`
      : (notificationReturnPath() ?? "/");
  return <AuthorizationCallback redirectTo={redirectTo} />;
}
