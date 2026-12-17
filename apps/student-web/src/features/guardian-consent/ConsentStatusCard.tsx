import { useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { AnimatePresence } from "framer-motion";
import { Button, ConfirmDialog, CountedTextarea } from "@teachmate/ui";
import type { EligibilityDecision, EligibilityReason, GrantView, ProcessingPurpose } from "./api";
import { useStudentConsent } from "./useStudentConsent";

const PURPOSE_LABELS: Record<ProcessingPurpose, string> = {
  CORE_ASSESSMENT: "Làm bài kiểm tra và luyện tập",
  LEARNING_ANALYTICS: "Phân tích và thống kê học tập",
  GUARDIAN_DISCLOSURE: "Chia sẻ tiến độ cho người giám hộ",
  RESEARCH: "Nghiên cứu cải tiến giáo dục",
  MODEL_TRAINING: "Huấn luyện mô hình AI",
  OPTIONAL_TELEMETRY: "Đo lường trải nghiệm tùy chọn",
};

const REASON_LABELS: Record<EligibilityReason, string> = {
  CONSENT_VALID: "Đã có đồng ý hợp lệ",
  INDEPENDENT_BASIS: "Áp dụng theo căn cứ độc lập",
  NOT_REQUIRED_BY_POLICY: "Không cần người giám hộ xác nhận",
  POLICY_UNKNOWN: "Chưa có chính sách hiệu lực",
  JURISDICTION_UNKNOWN: "Chưa xác định khu vực",
  AGE_GROUP_UNKNOWN: "Chưa khai báo nhóm tuổi",
  CONSENT_MISSING: "Chờ người giám hộ xác nhận",
  CONSENT_EXPIRED: "Đồng ý đã hết hạn",
  CONSENT_WITHDRAWN: "Người giám hộ đã thu hồi",
  CONSENT_DISPUTED: "Đang tranh chấp",
};

export function ConsentStatusCard({ session }: { session: LoginSession }) {
  const state = useStudentConsent(session);
  const [selectedAgeGroup, setSelectedAgeGroup] = useState<string | null>(null);
  const [ageError, setAgeError] = useState("");
  const [disputeTarget, setDisputeTarget] = useState<GrantView | null>(null);
  const [disputeReason, setDisputeReason] = useState("");
  const [disputeError, setDisputeError] = useState("");

  if (!state.allowed || state.loading) return null;

  if (state.loadError) {
    return (
      <section
        className="border-danger/40 bg-danger-soft space-y-3 rounded-2xl border p-5"
        aria-label="Trạng thái đồng ý xử lý dữ liệu"
      >
        <p role="alert" className="text-danger text-sm font-medium">
          {state.loadError}
        </p>
        <Button
          type="button"
          className="border-line bg-paper text-ink enabled:hover:border-brand enabled:hover:bg-brand-soft min-h-11 rounded-lg border px-4 py-2 text-sm font-semibold"
          onClick={state.reload}
        >
          Thử lại
        </Button>
      </section>
    );
  }

  if (!state.data?.enforcementActive) return null;

  const { data } = state;
  const policy = data.policy;
  const effectiveAgeGroup = selectedAgeGroup ?? data.ageGroupCode ?? "";
  const activeGrants = data.grants.filter((grant) => grant.status === "ACTIVE");

  async function handleAgeSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    state.clearActionFeedback();
    if (!effectiveAgeGroup) {
      setAgeError("Vui lòng chọn nhóm tuổi của bạn.");
      return;
    }
    setAgeError("");
    await state.saveAgeGroup(effectiveAgeGroup);
  }

  async function handleDisputeConfirm() {
    if (!disputeTarget) return;
    const trimmed = disputeReason.trim();
    if (!trimmed) {
      setDisputeError("Vui lòng nhập lý do tranh chấp (tối đa 500 ký tự).");
      return;
    }
    setDisputeError("");
    const ok = await state.dispute(disputeTarget.id, trimmed);
    if (ok) {
      setDisputeTarget(null);
      setDisputeReason("");
    }
  }

  return (
    <section
      className="border-line bg-paper min-w-0 space-y-5 rounded-2xl border p-5 sm:p-6"
      aria-labelledby="student-consent-title"
    >
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <span className="text-brand inline-flex items-center gap-2 text-sm font-semibold">
            <ShieldIcon /> Quyền riêng tư & Đồng ý dữ liệu
          </span>
          <h2 id="student-consent-title" className="text-xl font-bold">
            Trạng thái đồng ý xử lý dữ liệu
          </h2>
          <p className="text-muted text-sm">
            Một số hoạt động học tập chỉ khả dụng khi có xác nhận hợp lệ theo chính sách hiện hành.
          </p>
        </div>
        {policy && (
          <span className="bg-brand-soft text-ink rounded-full px-3 py-1 text-xs font-semibold">
            Khu vực {policy.jurisdiction} · Phiên bản {policy.version}
          </span>
        )}
      </div>

      {(state.notice || state.actionError) && (
        <p
          role={state.actionError ? "alert" : "status"}
          className={`rounded-xl border p-3.5 text-sm font-medium ${
            state.actionError
              ? "border-danger/40 bg-danger-soft text-danger"
              : "border-brand/30 bg-brand-soft text-ink"
          }`}
        >
          {state.actionError || state.notice}
        </p>
      )}

      {policy && policy.ageGroups.length > 0 && (
        <form
          className="border-line bg-app/50 min-w-0 space-y-3 rounded-xl border p-4"
          onSubmit={(event) => void handleAgeSubmit(event)}
          noValidate
        >
          <fieldset className="min-w-0 space-y-2.5">
            <legend className="text-sm font-semibold">Nhóm tuổi của bạn</legend>
            <div className="grid min-w-0 gap-2 sm:grid-cols-2">
              {policy.ageGroups.map((group) => (
                <label
                  key={group.code}
                  className="border-line bg-paper flex min-w-0 cursor-pointer items-start gap-2.5 rounded-xl border p-3"
                >
                  <input
                    type="radio"
                    name="ageGroupCode"
                    value={group.code}
                    checked={effectiveAgeGroup === group.code}
                    disabled={state.busy}
                    className="accent-brand mt-1 size-4 shrink-0"
                    onChange={() => {
                      setAgeError("");
                      state.clearActionFeedback();
                      setSelectedAgeGroup(group.code);
                    }}
                  />
                  <span className="min-w-0 flex-1 break-words text-sm font-medium">
                    {group.label}
                  </span>
                </label>
              ))}
            </div>
          </fieldset>
          {ageError && (
            <p role="alert" className="text-danger text-sm font-medium">
              {ageError}
            </p>
          )}
          <Button
            type="submit"
            disabled={state.busy}
            aria-busy={state.busy}
            className="bg-brand text-white min-h-11 w-full rounded-lg px-4 py-2 text-sm font-semibold enabled:hover:brightness-95 disabled:opacity-50 sm:w-auto"
          >
            {state.busy ? "Đang lưu…" : "Lưu nhóm tuổi"}
          </Button>
        </form>
      )}

      {data.decisions.length > 0 && (
        <div className="space-y-2.5">
          <h3 className="text-sm font-semibold">Điều kiện theo từng mục đích</h3>
          <ul className="grid min-w-0 gap-3 sm:grid-cols-2">
            {data.decisions.map((decision) => (
              <DecisionItem key={decision.purpose} decision={decision} />
            ))}
          </ul>
        </div>
      )}

      {activeGrants.length > 0 && (
        <div className="border-line space-y-2.5 border-t pt-4">
          <h3 className="text-sm font-semibold">Xác nhận đang hiệu lực</h3>
          <ul className="space-y-2">
            {activeGrants.map((grant) => (
              <li
                key={grant.id}
                className="border-line bg-app/40 flex flex-col gap-2 rounded-xl border p-3.5 sm:flex-row sm:items-center sm:justify-between"
              >
                <div className="min-w-0 space-y-0.5">
                  <p className="break-words text-sm font-semibold">
                    {PURPOSE_LABELS[grant.purpose]}
                  </p>
                  <p className="text-muted text-xs">
                    Xác nhận lúc {formatDateTime(grant.grantedAt)} · Phiên bản {grant.policyVersion}
                  </p>
                </div>
                <Button
                  type="button"
                  disabled={state.busy}
                  className="border-danger/30 bg-danger-soft text-danger enabled:hover:bg-danger min-h-11 w-full shrink-0 rounded-lg border px-3 py-2 text-xs font-semibold enabled:hover:text-white disabled:opacity-50 sm:w-auto"
                  onClick={() => {
                    state.clearActionFeedback();
                    setDisputeReason("");
                    setDisputeError("");
                    setDisputeTarget(grant);
                  }}
                >
                  Tranh chấp
                </Button>
              </li>
            ))}
          </ul>
        </div>
      )}

      <AnimatePresence>
        {disputeTarget && (
          <ConfirmDialog
            title={`Tranh chấp xác nhận: ${PURPOSE_LABELS[disputeTarget.purpose]}?`}
            description="Nếu xác nhận này không phải do người giám hộ hợp pháp của bạn thực hiện, hãy gửi tranh chấp để vô hiệu hóa ngay."
            confirmLabel="Gửi tranh chấp"
            warning
            busy={state.busy}
            onCancel={() => {
              if (!state.busy) setDisputeTarget(null);
            }}
            onConfirm={() => void handleDisputeConfirm()}
          >
            <div className="mt-4">
              <CountedTextarea
                label="Lý do tranh chấp (bắt buộc)"
                value={disputeReason}
                limit={500}
                required
                disabled={state.busy}
                error={disputeError || state.actionError || undefined}
                onChange={(next) => {
                  setDisputeError("");
                  state.clearActionFeedback();
                  setDisputeReason(next);
                }}
              />
            </div>
          </ConfirmDialog>
        )}
      </AnimatePresence>
    </section>
  );
}

function DecisionItem({ decision }: { decision: EligibilityDecision }) {
  return (
    <li className="border-line bg-app/40 min-w-0 space-y-1.5 rounded-xl border p-3.5">
      <div className="flex flex-wrap items-start justify-between gap-2">
        <span className="min-w-0 break-words text-sm font-semibold">
          {PURPOSE_LABELS[decision.purpose]}
        </span>
        <span
          className={`shrink-0 rounded-full px-2.5 py-0.5 text-xs font-semibold ${
            decision.eligible ? "bg-brand-soft text-ink" : "bg-danger-soft text-danger"
          }`}
        >
          {decision.eligible ? "Đủ điều kiện" : "Chưa đủ điều kiện"}
        </span>
      </div>
      <p className="text-muted text-xs">{REASON_LABELS[decision.reason]}</p>
    </li>
  );
}

function ShieldIcon() {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 24 24"
      className="size-4 shrink-0"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.75"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d="M12 3 4 6.5v5.5c0 4.6 3.4 8.2 8 9.5 4.6-1.3 8-4.9 8-9.5V6.5L12 3Z" />
      <path d="m9 12 2 2 4-4" />
    </svg>
  );
}

function formatDateTime(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    timeZone: "Asia/Ho_Chi_Minh",
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}
