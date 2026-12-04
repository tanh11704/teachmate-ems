import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { useAuthSession } from "@teachmate/auth/react";
import type { LoginSession } from "@teachmate/auth";
import { AccountMenu } from "@teachmate/ui";
import { ReportDialog } from "./ReportDialog";
import { useLinkedChildren } from "../guardian-links/useLinkedChildren";

export function AccountSafetyMenu() {
  const session = useAuthSession()?.session;
  const navigate = useNavigate();
  const [report, setReport] = useState(false);
  if (!session) return null;
  return (
    <>
      <AccountMenu
        items={[
          { label: "Báo cáo tài khoản", select: () => setReport(true) },
          {
            label: "Quyết định kiểm duyệt của tôi",
            select: () => navigate("/moderation-decisions"),
          },
        ]}
      />
      {report && (
        <LinkedReport
          key={session.accessToken}
          session={session}
          onClose={() => setReport(false)}
        />
      )}
    </>
  );
}

function LinkedReport({ session, onClose }: { session: LoginSession; onClose: () => void }) {
  const data = useLinkedChildren(session);
  const targets = data.data
    .filter((child) => child.studentId !== session.user.id)
    .map((child) => ({
      id: child.studentId,
      name: child.studentDisplayName || "Học sinh chưa cập nhật tên",
    }));
  return (
    <ReportDialog
      token={session.accessToken}
      targets={targets}
      loading={data.loading}
      loadError={data.error}
      onRetry={data.refresh}
      onClose={onClose}
    />
  );
}
