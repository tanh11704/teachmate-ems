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
import { LinkedChildren } from "../../features/guardian-links/LinkedChildren";
import { AcceptGuardianInvitation } from "../../features/guardian-links/AcceptGuardianInvitation";
import { ChildConsentPage } from "../../features/guardian-consent/ChildConsentPage";
import { BrowserRouter, Route, Routes } from "react-router-dom";
import { ParentLayout } from "../layouts/ParentLayout";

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
          <Route path="/guardian-links/accept" element={<AcceptGuardianInvitation />} />
          <Route element={<ProtectedLayout />}>
            <Route path="notification-preferences" element={<NotificationPreferencesPage />} />
            <Route path="moderation-decisions" element={<ModerationDecisionsPage />} />
            <Route path="children/:studentId/consent" element={<ChildConsentPage />} />
            <Route index element={<LinkedChildren />} />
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
