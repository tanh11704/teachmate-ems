import {
  AuthProvider,
  AuthorizationCallback,
  CentralAuthRedirect,
  hasPermission,
  hasPortalAccess,
  useAuthSession,
} from "@teachmate/auth/react";
import { BrowserRouter, Navigate, Outlet, Route, Routes } from "react-router-dom";
import { TaxonomyPage } from "../features/taxonomy/TaxonomyPage";
import { PlansPage } from "../features/plans/PlansPage";
import { SubscriptionsPage } from "../features/subscriptions/SubscriptionsPage";
import { PlatformAdminPage } from "../features/platform-admin/PlatformAdminPage";
import { FeatureFlagsPage } from "../features/feature-flags/FeatureFlagsPage";
import { AuditTrailPage } from "../features/audit-trail/AuditTrailPage";
import { ModerationPage } from "../features/moderation/ModerationPage";
import { packAuthorWorkspace, packReviewWorkspace } from "../features/question-packs/api";
import { QuestionPacksPage } from "../features/question-packs/QuestionPacksPage";
import { QuestionPackReviewPage } from "../features/question-packs/QuestionPackReviewPage";
import { AuditPage } from "./AuditPage";
import { AccountsPage } from "./AccountsPage";
import { AdminLayout } from "./AdminLayout";
import { Dashboard } from "./Dashboard";
import { RolesPage } from "./RolesPage";

const apiUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
const authUrl = import.meta.env.VITE_AUTH_WEB_URL ?? "http://localhost:5176";

export function App() {
  return (
    <AuthProvider baseUrl={apiUrl} workspace="ADMIN">
      <BrowserRouter>
        <Routes>
          <Route path="/login" element={<CentralAuthRedirect authUrl={authUrl} path="login" />} />
          <Route path="/auth/callback" element={<AuthorizationCallback />} />
          <Route element={<ProtectedAdmin />}>
            <Route element={<AdminLayout />}>
              <Route path="question-packs" element={<QuestionPacksRoute />} />
              <Route path="question-pack-reviews" element={<QuestionPackReviewRoute />} />
              <Route element={<SystemRoutes />}>
                <Route index element={<Dashboard />} />
                <Route path="roles" element={<TokenPage page="roles" />} />
                <Route path="audit" element={<TokenPage page="audit" />} />
                <Route path="audit-trail" element={<TokenPage page="audit-trail" />} />
                <Route path="accounts" element={<TokenPage page="accounts" />} />
                <Route path="tenants" element={<TokenPage page="tenants" />} />
                <Route path="curriculum" element={<CurriculumRoute />} />
                <Route path="plans" element={<TokenPage page="plans" />} />
                <Route path="subscriptions" element={<TokenPage page="subscriptions" />} />
                <Route path="feature-flags" element={<TokenPage page="feature-flags" />} />
                <Route path="moderation" element={<TokenPage page="moderation" />} />
              </Route>
            </Route>
          </Route>
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </BrowserRouter>
    </AuthProvider>
  );
}

function ProtectedAdmin() {
  const auth = useAuthSession();
  const session = auth?.session;
  if (
    !session ||
    (!packAuthorWorkspace(session) &&
      !packReviewWorkspace(session) &&
      !(hasPortalAccess(session, "ADMIN") && hasPermission(session, "SYSTEM_MANAGE")))
  ) {
    return <CentralAuthRedirect authUrl={authUrl} path="login" />;
  }
  return <Outlet />;
}

function SystemRoutes() {
  const session = useAuthSession()?.session;
  if (session && hasPortalAccess(session, "ADMIN") && hasPermission(session, "SYSTEM_MANAGE"))
    return <Outlet />;
  const reviewOnly = session && !packAuthorWorkspace(session) && packReviewWorkspace(session);
  return <Navigate to={reviewOnly ? "/question-pack-reviews" : "/question-packs"} replace />;
}

function QuestionPackReviewRoute() {
  const session = useAuthSession()?.session;
  if (!session) return null;
  const workspaceId = packReviewWorkspace(session);
  if (!workspaceId)
    return (
      <p role="alert" className="bg-danger-soft text-danger rounded-xl p-4">
        Bạn không có quyền duyệt gói câu hỏi trong workspace nền tảng.
      </p>
    );
  return (
    <QuestionPackReviewPage
      key={`${session.user.id}/${workspaceId}`}
      workspaceId={workspaceId}
      token={session.accessToken}
    />
  );
}

function QuestionPacksRoute() {
  const session = useAuthSession()?.session;
  if (!session) return null;
  const workspaceId = packAuthorWorkspace(session);
  if (!workspaceId)
    return (
      <p role="alert" className="bg-danger-soft text-danger rounded-xl p-4">
        Bạn không có quyền quản lý gói câu hỏi.
      </p>
    );
  return (
    <QuestionPacksPage
      key={`${session.user.id}/${workspaceId}`}
      workspaceId={workspaceId}
      token={session.accessToken}
    />
  );
}

function CurriculumRoute() {
  const session = useAuthSession()?.session;
  return session ? <TaxonomyPage session={session} /> : null;
}

function TokenPage({
  page,
}: {
  page:
    | "roles"
    | "accounts"
    | "subscriptions"
    | "tenants"
    | "audit"
    | "audit-trail"
    | "plans"
    | "feature-flags"
    | "moderation";
}) {
  const session = useAuthSession()?.session;
  const token = session?.accessToken;
  if (!token) return null;
  if (page === "moderation") {
    const platform = session.user.memberships.find((item) => item.workspaceType === "PLATFORM");
    return (
      <ModerationPage
        key={token}
        token={token}
        currentAccountId={session.user.id}
        mayModerate={!!platform?.permissions.includes("MODERATION_MANAGE")}
        mayLock={!!platform?.permissions.includes("SYSTEM_MANAGE")}
      />
    );
  }
  if (page === "subscriptions") return <SubscriptionsPage key={token} token={token} />;
  if (page === "tenants")
    return <PlatformAdminPage token={token} currentAccountId={session.user.id} />;
  if (page === "plans") return <PlansPage key={token} token={token} />;
  if (page === "feature-flags") return <FeatureFlagsPage key={token} token={token} />;
  if (page === "audit") return <AuditPage token={token} />;
  if (page === "audit-trail") return <AuditTrailPage key={token} token={token} />;
  return page === "roles" ? <RolesPage token={token} /> : <AccountsPage token={token} />;
}
