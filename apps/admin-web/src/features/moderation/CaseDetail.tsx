import { useState } from "react";
import { Button } from "@teachmate/ui";
import type { CaseAction, ModerationApi } from "./api";
import { accountStatusNames } from "../platform-admin/presentation";
import { ModerationBadge } from "./badges";
import { DecisionDialog } from "./DecisionDialog";
import { IconAlert, IconEyeOff, IconFlag, IconHistory, IconLock, IconSpinner } from "./icons";
import { actions, appealStatuses, caseStatuses, categories, formatTime } from "./presentation";
import { useCaseDetail } from "./useModerationQueue";

const choices = ["WARN", "HIDE_AVATAR", "LOCK", "DISMISS"] as const;
const icons = { WARN: IconAlert, HIDE_AVATAR: IconEyeOff, LOCK: IconLock, DISMISS: IconFlag };
const consequences: Record<CaseAction, string[]> = {
  WARN: ["Tài khoản nhận cảnh cáo và có thể khiếu nại trong 14 ngày."],
  HIDE_AVATAR: ["Hồ sơ chuyển sang ảnh đại diện mặc định. Tệp ảnh được giữ lại."],
  LOCK: [
    "Tài khoản bị khóa và mọi phiên đăng nhập bị thu hồi.",
    "Người dùng nhận hướng dẫn liên hệ hỗ trợ qua email đã xác minh.",
  ],
  DISMISS: ["Hồ sơ được đóng và người báo cáo nhận thông báo chung."],
};

export function CaseDetail({
  id,
  api,
  mayLock,
  currentAccountId,
  onChanged,
  readOnly = false,
}: {
  id: string;
  api: ModerationApi;
  mayLock: boolean;
  currentAccountId: string;
  onChanged?: () => void;
  readOnly?: boolean;
}) {
  const { detail, error, reload } = useCaseDetail(api, id);
  const [action, setAction] = useState<CaseAction | null>(null);
  const [result, setResult] = useState("");

  function finish(conflict: boolean) {
    setAction(null);
    setResult(
      conflict
        ? "Hồ sơ vừa thay đổi. Đã tải lại dữ liệu để bạn xem trước khi quyết định."
        : "Đã ghi quyết định kiểm duyệt.",
    );
    reload();
    onChanged?.();
  }

  return (
    <section
      className="border-line bg-paper min-w-0 rounded-2xl border p-4 sm:p-6"
      aria-label="Chi tiết hồ sơ"
    >
      <h2 className="font-display text-lg font-semibold">Chi tiết hồ sơ</h2>
      {result && (
        <p role="status" className="bg-brand-soft text-brand mt-3 rounded-xl p-3 text-sm">
          {result}
        </p>
      )}
      {error ? (
        <div className="mt-4 space-y-3">
          <p role="alert" className="text-danger text-sm">
            {error}
          </p>
          <Button onClick={reload}>Thử lại chi tiết</Button>
        </div>
      ) : !detail ? (
        <p role="status" className="text-muted mt-4 flex items-center gap-2 text-sm">
          <IconSpinner /> Đang tải hồ sơ…
        </p>
      ) : (
        <>
          <div className="border-line bg-app mt-4 flex flex-wrap items-start justify-between gap-3 rounded-xl border p-4">
            <div className="min-w-0">
              <p className="wrap-anywhere font-semibold">
                {detail.target.displayName || "Tài khoản chưa có tên"}
              </p>
              <p className="text-muted mt-1 text-sm">
                {detail.reportCount} báo cáo · Mở lúc {formatTime(detail.openedAt)}
              </p>
            </div>
            <div className="flex flex-wrap gap-2">
              <ModerationBadge tone={detail.status === "OPEN" ? "brand" : "neutral"}>
                {caseStatuses[detail.status]}
              </ModerationBadge>
              {detail.target.status && (
                <ModerationBadge tone={detail.target.status === "SUSPENDED" ? "danger" : "neutral"}>
                  {accountStatusNames[detail.target.status]}
                </ModerationBadge>
              )}
            </div>
          </div>

          <h3 className="mt-6 flex items-center gap-2 font-semibold">
            <IconFlag className="text-brand size-4" /> Báo cáo và bằng chứng
          </h3>
          <ul className="mt-3 grid gap-2">
            {detail.reports.map((report, index) => (
              <li
                key={`${report.createdAt}-${index}`}
                className="border-line min-w-0 rounded-xl border p-3"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <ModerationBadge>{categories[report.category]}</ModerationBadge>
                  <time className="text-muted text-xs" dateTime={report.createdAt}>
                    {formatTime(report.createdAt)}
                  </time>
                </div>
                {report.description && (
                  <p className="wrap-anywhere mt-2 whitespace-pre-wrap text-sm">
                    {report.description}
                  </p>
                )}
              </li>
            ))}
          </ul>

          <h3 className="mt-6 flex items-center gap-2 font-semibold">
            <IconHistory className="text-brand size-4" /> Lịch sử kiểm duyệt
          </h3>
          {detail.decisions.length === 0 ? (
            <p className="text-muted mt-2 text-sm">Chưa có quyết định.</p>
          ) : (
            <ol className="border-line ms-2 mt-3 space-y-3 border-s ps-4 text-sm">
              {detail.decisions.map((decision) => (
                <li key={decision.id} className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <strong>{actions[decision.action]}</strong>
                    <time className="text-muted text-xs" dateTime={decision.decidedAt}>
                      {formatTime(decision.decidedAt)}
                    </time>
                  </div>
                  <p className="wrap-anywhere mt-1 whitespace-pre-wrap">{decision.reason}</p>
                  {decision.moderator.email && (
                    <p className="text-muted wrap-anywhere text-xs">{decision.moderator.email}</p>
                  )}
                </li>
              ))}
            </ol>
          )}
          {!!detail.appeals.length && (
            <div className="mt-5 grid gap-2">
              <h3 className="font-semibold">Khiếu nại</h3>
              {detail.appeals.map((appeal) => (
                <article key={appeal.id} className="border-line rounded-xl border p-3 text-sm">
                  <ModerationBadge>{appealStatuses[appeal.status]}</ModerationBadge>
                  <p className="wrap-anywhere mt-2 whitespace-pre-wrap">{appeal.statement}</p>
                  {appeal.resolutionReason && (
                    <p className="text-muted wrap-anywhere mt-1">
                      Lý do giải quyết · {appeal.resolutionReason}
                    </p>
                  )}
                </article>
              ))}
            </div>
          )}
          {!readOnly && detail.status === "OPEN" && (
            <div className="border-line mt-6 border-t pt-4">
              <h3 className="mb-3 font-semibold">Ra quyết định</h3>
              <div className="flex flex-wrap gap-2">
                {choices
                  .filter(
                    (choice) =>
                      choice !== "LOCK" ||
                      (mayLock &&
                        detail.target.id !== currentAccountId &&
                        detail.target.status === "ACTIVE"),
                  )
                  .map((choice) => {
                    const Icon = icons[choice];
                    return (
                      <Button
                        key={choice}
                        type="button"
                        onClick={() => {
                          setResult("");
                          setAction(choice);
                        }}
                        className={`focus-visible:ring-brand/30 flex w-full items-center justify-center gap-2 rounded-lg border px-3 py-2.5 text-sm font-semibold focus-visible:ring-4 sm:w-auto ${choice === "LOCK" ? "border-danger/25 bg-danger-soft text-danger enabled:hover:bg-danger enabled:hover:text-white" : "border-line text-brand hover:border-brand/35 hover:bg-brand-soft"}`}
                      >
                        <Icon /> {actions[choice]}
                      </Button>
                    );
                  })}
              </div>
            </div>
          )}
          {action && (
            <DecisionDialog
              key={action}
              label={actions[action]}
              warning={action === "LOCK"}
              target={detail.target.displayName || "Tài khoản chưa có tên"}
              consequences={consequences[action]}
              submit={(reason) => api.decide(id, action, reason, detail.version)}
              onClose={() => setAction(null)}
              onDone={() => finish(false)}
              onConflict={() => finish(true)}
            />
          )}
        </>
      )}
    </section>
  );
}
