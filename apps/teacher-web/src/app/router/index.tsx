import { NotificationPreferencesPage } from "../../features/notification-preferences/NotificationPreferencesPage";
import { ModerationDecisionsPage } from "../../features/moderation-decisions/ModerationDecisionsPage";
import {
  AuthorizationCallback,
  ActiveWorkspaceProvider,
  AuthProvider,
  CentralAuthRedirect,
  hasPermission,
  hasPortalAccess,
  useAuthSession,
} from "@teachmate/auth/react";
import { lazy, Suspense } from "react";
import { BrowserRouter, Route, Routes } from "react-router-dom";
import { AssessmentPolicies } from "../../features/assessments/AssessmentPolicies";
import { AssessmentItemAnalysis } from "../../features/assessments/AssessmentItemAnalysis";
import { TeacherClassrooms } from "../../features/classrooms/TeacherClassrooms";
import { CurriculumPage } from "../../features/curriculum/CurriculumPage";
import { QuestionPackCatalogPage } from "../../features/question-pack-catalog/QuestionPackCatalogPage";
import { OrganizationMembers } from "../../features/members/OrganizationMembers";
import { OrganizationProfileManager } from "../../features/organization/OrganizationProfileManager";
import { UsageOverview } from "../../features/subscription/UsageOverview";
import { TeacherLayout } from "../layouts/TeacherLayout";

const QuestionBank = lazy(() =>
  import("../../features/questions/QuestionBank").then((module) => ({
    default: module.QuestionBank,
  })),
);

export function AppRouter() {
  return (
    <AuthProvider
      baseUrl={import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080"}
      googleClientId={import.meta.env.VITE_GOOGLE_CLIENT_ID}
      workspace="TEACHER"
    >
      <ActiveWorkspaceProvider portal="TEACHER">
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
              <Route path="notification-preferences" element={<NotificationPreferencesPage />} />
              <Route path="moderation-decisions" element={<ModerationDecisionsPage />} />
              <Route index element={<TeacherClassrooms />} />
              <Route path="assessments" element={<AssessmentPolicies />} />
              <Route
                path="assessments/:assessmentId/publications/:publicationId/item-analysis"
                element={<AssessmentItemAnalysis />}
              />
              <Route path="classrooms" element={<TeacherClassrooms />} />
              <Route path="curriculum" element={<CurriculumPage />} />
              <Route path="question-packs/:packId?" element={<QuestionPackCatalogPage />} />
              <Route path="organization" element={<OrganizationProfileManager />} />
              <Route path="members" element={<OrganizationMembers />} />
              <Route path="usage" element={<UsageOverview />} />
              <Route
                path="questions"
                element={
                  <Suspense
                    fallback={
                      <p className="text-muted py-12 text-center">Đang mở trình soạn câu hỏi…</p>
                    }
                  >
                    <QuestionBank />
                  </Suspense>
                }
              />
            </Route>
          </Routes>
        </BrowserRouter>
      </ActiveWorkspaceProvider>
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
