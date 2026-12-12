import { useState, type ReactNode } from "react";
import { Link, useParams } from "react-router-dom";
import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { AnimatePresence } from "framer-motion";
import { Button, ConfirmDialog, CountedTextarea } from "@teachmate/ui";
import type { ConsentStatus, GrantView, ProcessingPurpose, PurposeRule } from "./api";
import { guardianConsentAssets } from "./assets";
import {
  ArrowLeftIcon,
  BookCheckIcon,
  ChartIcon,
  EyeIcon,
  ShieldCheckIcon,
  SparkIcon,
} from "./icons";
import { useChildConsent } from "./useChildConsent";

const SECONDARY_PURPOSES = new Set<ProcessingPurpose>([
  "RESEARCH",
  "MODEL_TRAINING",
  "OPTIONAL_TELEMETRY",
]);

const PURPOSE_META: Record<
  ProcessingPurpose,
  { label: string; description: string; icon: () => ReactNode }
> = {
  CORE_ASSESSMENT: {
    label: "Làm bài kiểm tra và luyện tập",
    description: "Cho phép bắt đầu bài làm, lưu câu trả lời và thực hiện các bài đánh giá học tập.",
    icon: BookCheckIcon,
  },
  LEARNING_ANALYTICS: {
    label: "Phân tích và thống kê học tập",
    description: "Tổng hợp tiến độ, điểm mạnh và mức độ hoàn thành bài tập của học sinh.",
    icon: ChartIcon,
  },
  GUARDIAN_DISCLOSURE: {
    label: "Chia sẻ tiến độ cho người giám hộ",
    description: "Hiển thị kết quả và tình hình học tập của học sinh cho phụ huynh đã liên kết.",
    icon: EyeIcon,
  },
  RESEARCH: {
    label: "Nghiên cứu cải tiến giáo dục",
    description: "Dùng dữ liệu ẩn danh/tổng hợp để đánh giá chất lượng học liệu và phương pháp.",
    icon: SparkIcon,
  },
  MODEL_TRAINING: {
    label: "Huấn luyện mô hình AI",
    description: "Dùng dữ liệu luyện tập để cải thiện độ chính xác của mô hình gợi ý học tập.",
    icon: SparkIcon,
  },
  OPTIONAL_TELEMETRY: {
    label: "Đo lường trải nghiệm tùy chọn",
    description: "Ghi nhận thông tin tương tác giao diện để cải thiện tốc độ và độ ổn định.",
    icon: SparkIcon,
  },
};

const STATUS_BADGES: Record<ConsentStatus | "MISSING", { label: string; className: string }> = {
  ACTIVE: { label: "Đang hiệu lực", className: "bg-brand-soft text-brand" },
  WITHDRAWN: { label: "Đã thu hồi", className: "bg-app text-muted" },
  DISPUTED: { label: "Đang tranh chấp", className: "bg-danger-soft text-danger" },
  EXPIRED: { label: "Hết hạn", className: "bg-attention/25 text-ink" },
  MISSING: { label: "Chưa đồng ý", className: "bg-app text-muted" },
};

const primaryButtonClass =
  "bg-brand text-white enabled:hover:brightness-95 focus-visible:outline-brand inline-flex min-h-11 w-full items-center justify-center rounded-lg px-4 py-2.5 text-sm font-semibold disabled:opacity-50 sm:w-auto";
const secondaryButtonClass =
  "border-line bg-paper text-ink enabled:hover:border-brand enabled:hover:bg-brand-soft focus-visible:outline-brand inline-flex min-h-11 w-full items-center justify-center rounded-lg border px-4 py-2 text-sm font-semibold disabled:opacity-50 sm:w-auto";
const dangerButtonClass =
  "border-danger/30 bg-danger-soft text-danger enabled:hover:bg-danger enabled:hover:text-white focus-visible:outline-danger inline-flex min-h-11 w-full items-center justify-center rounded-lg border px-4 py-2 text-sm font-semibold disabled:opacity-50 sm:w-auto";

export function ChildConsentPage() {
  const { studentId } = useParams();
  const session = useAuthSession()?.session;
  if (!session) {
    return (
      <section className="w-full min-w-0 max-w-4xl space-y-5">
        <p role="alert" className="border-danger bg-danger-soft text-danger rounded-xl border p-5">
          Vui lòng đăng nhập bằng tài khoản phụ huynh để tiếp tục.
        </p>
      </section>
    );
  }
  return (
    <ChildConsentContent
      key={`${session.user.id}:${studentId ?? ""}`}
      session={session}
      studentId={studentId}
    />
  );
}

export function ChildConsentContent({
  session,
  studentId,
}: {
  session: LoginSession;
  studentId: string | undefined;
}) {
  const state = useChildConsent(session, studentId);
  const [selectedPurposes, setSelectedPurposes] = useState<ProcessingPurpose[]>([]);
  const [assertedRelationship, setAssertedRelationship] = useState(false);
  const [formError, setFormError] = useState("");
  const [dialog, setDialog] = useState<{
    mode: "withdraw" | "dispute";
    grant: GrantView;
  } | null>(null);
  const [reason, setReason] = useState("");
  const [dialogError, setDialogError] = useState("");

  if (!state.allowed || state.denied) {
    return (
      <section
        className="w-full min-w-0 max-w-4xl space-y-5"
        aria-labelledby="consent-denied-title"
      >
        <BackToChildren />
        <div className="border-danger/40 bg-danger-soft space-y-3 rounded-2xl border p-6">
          <h1 id="consent-denied-title" className="text-danger text-xl font-bold">
            Không tìm thấy học sinh hoặc bạn không có quyền
          </h1>
          <p className="text-ink text-sm">
            Vui lòng kiểm tra lại liên kết phụ huynh đang hoạt động và quyền quản lý đồng ý của tài
            khoản.
          </p>
        </div>
      </section>
    );
  }

  if (state.loading && !state.data) {
    return (
      <section className="w-full min-w-0 max-w-4xl space-y-5" aria-label="Đồng ý xử lý dữ liệu">
        <BackToChildren />
        <div
          role="status"
          aria-busy="true"
          className="border-line bg-paper space-y-4 rounded-2xl border p-6 motion-safe:animate-pulse"
        >
          <p className="text-muted text-sm font-medium">Đang tải thông tin đồng ý…</p>
          <div aria-hidden="true" className="bg-brand-soft h-5 w-32 rounded-full" />
          <div aria-hidden="true" className="bg-app h-8 w-2/3 rounded" />
          <div aria-hidden="true" className="grid gap-4 sm:grid-cols-2">
            <div className="bg-app h-36 rounded-xl" />
            <div className="bg-app h-36 rounded-xl" />
          </div>
        </div>
      </section>
    );
  }

  if (state.loadError || !state.data) {
    return (
      <section className="w-full min-w-0 max-w-4xl space-y-5" aria-label="Đồng ý xử lý dữ liệu">
        <BackToChildren />
        <div className="border-danger/40 bg-danger-soft space-y-4 rounded-2xl border p-6">
          <p role="alert" className="text-danger font-medium">
            {state.loadError || "Không thể tải thông tin đồng ý của học sinh."}
          </p>
          <Button type="button" className={secondaryButtonClass} onClick={state.reload}>
            Thử lại
          </Button>
        </div>
      </section>
    );
  }

  const { data } = state;
  const policy = data.policy;

  if (!policy) {
    return (
      <section className="w-full min-w-0 max-w-4xl space-y-5" aria-labelledby="consent-page-title">
        <BackToChildren />
        <header className="border-line bg-paper flex min-w-0 flex-col gap-3 rounded-2xl border p-5 sm:p-6">
          <span className="text-brand inline-flex items-center gap-2 text-sm font-semibold">
            <ShieldCheckIcon /> Đồng ý của người giám hộ
          </span>
          <h1 id="consent-page-title" className="break-words text-2xl font-bold sm:text-3xl">
            Đồng ý xử lý dữ liệu học tập
          </h1>
          <p className="text-muted break-words text-sm">
            Học sinh: <strong className="text-ink">{data.studentDisplayName}</strong>
          </p>
        </header>
        <div className="border-line bg-paper grid min-w-0 gap-5 rounded-2xl border p-6 sm:grid-cols-[minmax(0,1fr)_160px] sm:items-center">
          <div className="min-w-0 space-y-2">
            <h2 className="text-xl font-semibold">Chính sách chưa được công bố</h2>
            <p className="text-muted text-sm">
              Hiện chưa có chính sách xử lý dữ liệu được công bố cho khu vực của học sinh. Bạn chưa
              cần xác nhận đồng ý tại thời điểm này.
            </p>
          </div>
          <ConsentIllustration asset="emptyPolicy" />
        </div>
      </section>
    );
  }

  const consentRules = policy.purposes.filter((rule) => rule.basis === "CONSENT");
  const primaryRules = consentRules.filter((rule) => !SECONDARY_PURPOSES.has(rule.purpose));
  const secondaryRules = consentRules.filter((rule) => SECONDARY_PURPOSES.has(rule.purpose));

  const latestGrantByPurpose = new Map<ProcessingPurpose, GrantView>();
  for (const grant of data.grants) {
    const existing = latestGrantByPurpose.get(grant.purpose);
    if (!existing || Date.parse(grant.grantedAt) > Date.parse(existing.grantedAt)) {
      latestGrantByPurpose.set(grant.purpose, grant);
    }
  }

  const disputedPurposes = new Set(
    data.grants.filter((g) => g.status === "DISPUTED").map((g) => g.purpose),
  );
  const activeCurrentPurposes = new Set(
    data.grants
      .filter((g) => g.appliesToCurrentPolicy && g.status === "ACTIVE")
      .map((g) => g.purpose),
  );
  const grantableRules = consentRules.filter(
    (rule) => !activeCurrentPurposes.has(rule.purpose) && !disputedPurposes.has(rule.purpose),
  );

  function togglePurpose(purpose: ProcessingPurpose) {
    setFormError("");
    state.clearActionFeedback();
    setSelectedPurposes((current) =>
      current.includes(purpose)
        ? current.filter((item) => item !== purpose)
        : [...current, purpose],
    );
  }

  async function handleGrantSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    state.clearActionFeedback();
    if (selectedPurposes.length === 0) {
      setFormError("Vui lòng chọn ít nhất một mục đích xử lý dữ liệu.");
      return;
    }
    if (!assertedRelationship) {
      setFormError("Vui lòng đánh dấu ô xác nhận quan hệ giám hộ trước khi gửi.");
      return;
    }
    setFormError("");
    const ok = await state.grant(selectedPurposes, assertedRelationship);
    if (ok) {
      setSelectedPurposes([]);
      setAssertedRelationship(false);
    }
  }

  function openDialog(mode: "withdraw" | "dispute", grant: GrantView) {
    state.clearActionFeedback();
    setReason("");
    setDialogError("");
    setDialog({ mode, grant });
  }

  async function handleDialogConfirm() {
    if (!dialog) return;
    const trimmed = reason.trim();
    if (dialog.mode === "dispute" && !trimmed) {
      setDialogError("Vui lòng nhập lý do tranh chấp (tối đa 500 ký tự).");
      return;
    }
    setDialogError("");
    const ok =
      dialog.mode === "withdraw"
        ? await state.withdraw(dialog.grant.id, trimmed)
        : await state.dispute(dialog.grant.id, trimmed);
    if (ok) {
      setDialog(null);
      setReason("");
    }
  }

  return (
    <section className="w-full min-w-0 max-w-4xl space-y-6" aria-labelledby="consent-page-title">
      <BackToChildren />

      <header className="border-line bg-paper grid min-w-0 gap-4 rounded-2xl border p-5 sm:grid-cols-[minmax(0,1fr)_160px] sm:items-center sm:p-6">
        <div className="min-w-0 space-y-2.5">
          <span className="text-brand inline-flex items-center gap-2 text-sm font-semibold">
            <ShieldCheckIcon /> Đồng ý của người giám hộ
          </span>
          <h1 id="consent-page-title" className="break-words text-2xl font-bold sm:text-3xl">
            Đồng ý xử lý dữ liệu học tập
          </h1>
          <p className="text-muted break-words text-sm">
            Học sinh: <strong className="text-ink">{data.studentDisplayName}</strong>
          </p>
          <div className="flex flex-wrap items-center gap-2 pt-1">
            <span className="bg-brand-soft text-brand rounded-full px-3 py-1 text-xs font-semibold">
              Khu vực {policy.jurisdiction} · Phiên bản {policy.version}
            </span>
            <span className="bg-app text-muted rounded-full px-3 py-1 text-xs font-medium">
              Hiệu lực từ {formatDateTime(policy.effectiveFrom)}
            </span>
            {!data.enforcementActive && (
              <span className="bg-attention/25 text-ink rounded-full px-3 py-1 text-xs font-semibold">
                Chế độ chuẩn bị (chưa bật bắt buộc)
              </span>
            )}
          </div>
        </div>
        <ConsentIllustration asset="header" />
      </header>

      {(state.notice || state.actionError) && (
        <div
          role={state.actionError ? "alert" : "status"}
          aria-live="polite"
          className={`rounded-xl border p-4 text-sm font-medium ${
            state.actionError
              ? "border-danger/40 bg-danger-soft text-danger"
              : "border-brand/30 bg-brand-soft text-ink"
          }`}
        >
          {state.actionError || state.notice}
        </div>
      )}

      <div className="space-y-3">
        <h2 className="text-xl font-semibold">Trạng thái theo từng mục đích</h2>
        <div className="grid min-w-0 gap-4 sm:grid-cols-2">
          {policy.purposes.map((rule) => (
            <PurposeCard
              key={rule.purpose}
              rule={rule}
              grant={resolveCardGrant(data.grants, rule.purpose)}
              latestGrant={latestGrantByPurpose.get(rule.purpose)}
              busy={state.busy}
              onWithdraw={(grant) => openDialog("withdraw", grant)}
              onDispute={(grant) => openDialog("dispute", grant)}
            />
          ))}
        </div>
      </div>

      {consentRules.length > 0 && (
        <form
          className="border-line bg-paper min-w-0 space-y-5 rounded-2xl border p-5 sm:p-6"
          onSubmit={(event) => void handleGrantSubmit(event)}
          noValidate
        >
          <div className="space-y-1">
            <h2 className="text-xl font-semibold">Xác nhận đồng ý mới</h2>
            <p className="text-muted text-sm">
              Chọn rõ từng mục đích bạn đồng ý cho phép áp dụng theo phiên bản chính sách hiện hành.
            </p>
          </div>

          {grantableRules.length === 0 ? (
            <p className="bg-app text-muted rounded-xl p-4 text-sm">
              {disputedPurposes.size > 0
                ? "Các mục đích còn lại đang có tranh chấp hoặc đã được xác nhận ở phiên bản hiện hành."
                : "Tất cả mục đích cần đồng ý đều đang có hiệu lực dưới phiên bản hiện hành."}
            </p>
          ) : (
            <>
              {primaryRules.length > 0 && (
                <fieldset className="min-w-0 space-y-3">
                  <legend className="text-sm font-semibold">Mục đích chính</legend>
                  <div className="space-y-2.5">
                    {primaryRules.map((rule) => (
                      <PurposeCheckbox
                        key={rule.purpose}
                        rule={rule}
                        checked={selectedPurposes.includes(rule.purpose)}
                        alreadyActive={activeCurrentPurposes.has(rule.purpose)}
                        disputed={disputedPurposes.has(rule.purpose)}
                        disabled={state.busy}
                        onToggle={() => togglePurpose(rule.purpose)}
                      />
                    ))}
                  </div>
                </fieldset>
              )}

              {secondaryRules.length > 0 && (
                <fieldset className="border-line bg-app/60 min-w-0 space-y-3 rounded-xl border p-4">
                  <legend className="px-1 text-sm font-semibold">
                    Mục đích bổ sung (tùy chọn)
                  </legend>
                  <p className="text-muted text-xs">
                    Mặc định không chọn. Các mục đích này hoàn toàn tách biệt với việc làm bài học
                    tập.
                  </p>
                  <div className="space-y-2.5">
                    {secondaryRules.map((rule) => (
                      <PurposeCheckbox
                        key={rule.purpose}
                        rule={rule}
                        checked={selectedPurposes.includes(rule.purpose)}
                        alreadyActive={activeCurrentPurposes.has(rule.purpose)}
                        disputed={disputedPurposes.has(rule.purpose)}
                        disabled={state.busy}
                        onToggle={() => togglePurpose(rule.purpose)}
                      />
                    ))}
                  </div>
                </fieldset>
              )}

              <label className="border-line bg-app/50 flex min-w-0 cursor-pointer items-start gap-3 rounded-xl border p-4">
                <input
                  type="checkbox"
                  className="accent-brand mt-1 size-4 shrink-0"
                  checked={assertedRelationship}
                  disabled={state.busy}
                  onChange={(event) => {
                    setFormError("");
                    setAssertedRelationship(event.target.checked);
                  }}
                />
                <span className="min-w-0 flex-1 break-words text-sm font-medium leading-relaxed">
                  {policy.relationshipAssertion}
                </span>
              </label>

              {formError && (
                <p role="alert" className="text-danger text-sm font-medium">
                  {formError}
                </p>
              )}

              <div className="flex flex-wrap items-center gap-3">
                <Button
                  type="submit"
                  className={primaryButtonClass}
                  disabled={state.busy}
                  aria-busy={state.busy}
                >
                  {state.busy ? "Đang xác nhận…" : "Xác nhận đồng ý"}
                </Button>
              </div>
            </>
          )}
        </form>
      )}

      {data.grants.length > 0 && (
        <details className="border-line bg-paper rounded-2xl border p-5">
          <summary className="cursor-pointer font-semibold">
            Lịch sử xác nhận ({data.grants.length})
          </summary>
          <ul className="mt-4 space-y-3 text-sm">
            {data.grants.map((grant) => (
              <li
                key={grant.id}
                className="border-line flex flex-col gap-1 border-b pb-3 last:border-b-0 last:pb-0"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="font-semibold">{PURPOSE_META[grant.purpose].label}</span>
                  <span
                    className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${STATUS_BADGES[grant.status].className}`}
                  >
                    {STATUS_BADGES[grant.status].label}
                  </span>
                </div>
                <p className="text-muted text-xs">
                  Phiên bản {grant.policyVersion} ({grant.jurisdiction}) · Xác nhận lúc{" "}
                  {formatDateTime(grant.grantedAt)}
                  {grant.withdrawnAt ? ` · Thu hồi lúc ${formatDateTime(grant.withdrawnAt)}` : ""}
                  {grant.disputedAt ? ` · Tranh chấp lúc ${formatDateTime(grant.disputedAt)}` : ""}
                </p>
              </li>
            ))}
          </ul>
        </details>
      )}

      <AnimatePresence>
        {dialog && (
          <ConfirmDialog
            title={
              dialog.mode === "withdraw"
                ? `Thu hồi đồng ý: ${PURPOSE_META[dialog.grant.purpose].label}?`
                : `Mở tranh chấp: ${PURPOSE_META[dialog.grant.purpose].label}?`
            }
            description={
              dialog.mode === "withdraw"
                ? "Sau khi thu hồi, mục đích này sẽ không còn hiệu lực cho các lượt xử lý mới. Bạn có thể cấp lại sau."
                : "Tranh chấp làm mất hiệu lực đồng ý ngay lập tức và chặn cấp lại mục đích này cho tới khi được xử lý."
            }
            confirmLabel={dialog.mode === "withdraw" ? "Xác nhận thu hồi" : "Gửi tranh chấp"}
            warning={dialog.mode === "dispute"}
            busy={state.busy}
            onCancel={() => {
              if (!state.busy) setDialog(null);
            }}
            onConfirm={() => void handleDialogConfirm()}
          >
            <div className="mt-4 space-y-3">
              <CountedTextarea
                label={
                  dialog.mode === "withdraw"
                    ? "Lý do thu hồi (không bắt buộc)"
                    : "Lý do tranh chấp (bắt buộc)"
                }
                value={reason}
                limit={500}
                required={dialog.mode === "dispute"}
                disabled={state.busy}
                error={dialogError || state.actionError || undefined}
                onChange={(next) => {
                  setDialogError("");
                  state.clearActionFeedback();
                  setReason(next);
                }}
              />
            </div>
          </ConfirmDialog>
        )}
      </AnimatePresence>
    </section>
  );
}

function resolveCardGrant(grants: GrantView[], purpose: ProcessingPurpose): GrantView | undefined {
  const currentGrants = grants
    .filter((g) => g.purpose === purpose && g.appliesToCurrentPolicy)
    .sort((a, b) => Date.parse(b.grantedAt) - Date.parse(a.grantedAt));
  if (currentGrants[0]) return currentGrants[0];
  const disputed = grants.find((g) => g.purpose === purpose && g.status === "DISPUTED");
  if (disputed) return disputed;
  return grants
    .filter((g) => g.purpose === purpose)
    .sort((a, b) => Date.parse(b.grantedAt) - Date.parse(a.grantedAt))[0];
}

function PurposeCard({
  rule,
  grant,
  latestGrant,
  busy,
  onWithdraw,
  onDispute,
}: {
  rule: PurposeRule;
  grant?: GrantView;
  latestGrant?: GrantView;
  busy: boolean;
  onWithdraw: (grant: GrantView) => void;
  onDispute: (grant: GrantView) => void;
}) {
  const meta = PURPOSE_META[rule.purpose];
  const Icon = meta.icon;
  const isSecondary = SECONDARY_PURPOSES.has(rule.purpose);

  let badge = STATUS_BADGES.MISSING;
  if (rule.basis === "INDEPENDENT_BASIS_APPROVED") {
    badge = { label: "Căn cứ độc lập", className: "bg-brand-soft text-brand" };
  } else if (grant) {
    if (grant.status === "DISPUTED") badge = STATUS_BADGES.DISPUTED;
    else if (grant.appliesToCurrentPolicy) badge = STATUS_BADGES[grant.status];
  }

  const canActOnGrant =
    rule.basis === "CONSENT" &&
    grant &&
    grant.status === "ACTIVE" &&
    (grant.appliesToCurrentPolicy || latestGrant?.id === grant.id);

  return (
    <article className="border-line bg-paper flex min-w-0 flex-col justify-between gap-4 rounded-2xl border p-5">
      <div className="min-w-0 space-y-3">
        <div className="flex flex-wrap items-start justify-between gap-2">
          <div className="flex min-w-0 items-center gap-2">
            <span className="bg-brand-soft text-brand grid size-8 shrink-0 place-items-center rounded-lg">
              <Icon />
            </span>
            <h3 className="min-w-0 break-words text-base font-semibold">{meta.label}</h3>
          </div>
          <span
            className={`shrink-0 rounded-full px-2.5 py-1 text-xs font-semibold ${badge.className}`}
          >
            {badge.label}
          </span>
        </div>

        <p className="text-muted break-words text-sm">{meta.description}</p>

        <div className="text-muted space-y-1 text-xs">
          {isSecondary && <p className="text-brand font-semibold">Mục đích bổ sung (tùy chọn)</p>}
          {rule.basis === "CONSENT" && rule.consentTtlDays !== null && (
            <p>Thời hạn hiệu lực: {rule.consentTtlDays} ngày</p>
          )}
          {grant && grant.appliesToCurrentPolicy && (
            <p>Xác nhận lúc: {formatDateTime(grant.grantedAt)}</p>
          )}
          {grant && !grant.appliesToCurrentPolicy && grant.status !== "DISPUTED" && (
            <p>
              Xác nhận trước đây thuộc phiên bản {grant.policyVersion}; cần xác nhận lại theo phiên
              bản hiện hành.
            </p>
          )}
          {grant?.expiresAt && grant.appliesToCurrentPolicy && (
            <p>Hết hạn lúc: {formatDateTime(grant.expiresAt)}</p>
          )}
          {grant?.status === "DISPUTED" && (
            <p className="text-danger font-medium">
              Đang có tranh chấp — không thể cấp lại mục đích này trên hệ thống cho tới khi được xử
              lý.
            </p>
          )}
          {rule.retentionNote && <p className="break-words">Lưu giữ: {rule.retentionNote}</p>}
        </div>
      </div>

      {canActOnGrant && (
        <div className="border-line flex flex-col gap-2 border-t pt-3 sm:flex-row sm:flex-wrap">
          <Button
            type="button"
            className={secondaryButtonClass}
            disabled={busy}
            onClick={() => onWithdraw(grant)}
          >
            Thu hồi
          </Button>
          <Button
            type="button"
            className={dangerButtonClass}
            disabled={busy}
            onClick={() => onDispute(grant)}
          >
            Tranh chấp
          </Button>
        </div>
      )}
    </article>
  );
}

function PurposeCheckbox({
  rule,
  checked,
  alreadyActive,
  disputed,
  disabled,
  onToggle,
}: {
  rule: PurposeRule;
  checked: boolean;
  alreadyActive: boolean;
  disputed: boolean;
  disabled: boolean;
  onToggle: () => void;
}) {
  const meta = PURPOSE_META[rule.purpose];
  const isDisabled = disabled || alreadyActive || disputed;
  return (
    <label
      className={`border-line flex min-w-0 items-start gap-3 rounded-xl border p-3.5 ${
        isDisabled ? "bg-app/70 cursor-not-allowed opacity-70" : "bg-paper cursor-pointer"
      }`}
    >
      <input
        type="checkbox"
        className="accent-brand mt-1 size-4 shrink-0"
        checked={alreadyActive ? true : checked}
        disabled={isDisabled}
        onChange={onToggle}
      />
      <span className="min-w-0 flex-1 space-y-0.5">
        <span className="block break-words text-sm font-semibold">{meta.label}</span>
        <span className="text-muted block break-words text-xs">
          {alreadyActive
            ? "Đang hiệu lực dưới chính sách hiện hành."
            : disputed
              ? "Đang tranh chấp — tạm khóa cấp lại."
              : meta.description}
        </span>
      </span>
    </label>
  );
}

function BackToChildren() {
  return (
    <Link
      to="/"
      className="action-link text-brand inline-flex items-center gap-1.5 text-sm font-semibold"
    >
      <ArrowLeftIcon /> Quay lại danh sách con
    </Link>
  );
}

function ConsentIllustration({ asset }: { asset: keyof typeof guardianConsentAssets }) {
  const [imageState, setImageState] = useState<"loading" | "loaded" | "failed">("loading");
  const target = guardianConsentAssets[asset];
  return (
    <div
      aria-hidden="true"
      className="bg-brand-soft text-brand relative aspect-[3/2] w-full max-w-40 justify-self-start overflow-hidden rounded-xl sm:justify-self-end"
    >
      {imageState !== "loaded" && (
        <svg className="h-full w-full" viewBox="0 0 120 80" fill="none">
          <ellipse cx="60" cy="40" rx="38" ry="29" fill="currentColor" opacity=".1" />
          <path
            d="M60 17c10 6 18 7 26 9v14c0 14-10 23-26 28-16-5-26-14-26-28V26c8-2 16-3 26-9Z"
            fill="var(--paper)"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinejoin="round"
          />
          <path
            d="m50 41 6.5 6.5L72 32"
            stroke="var(--twin-aqua)"
            strokeWidth="3"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </svg>
      )}
      {imageState !== "failed" && (
        <img
          {...target}
          loading="lazy"
          className={`absolute inset-0 h-full w-full object-cover ${imageState === "loading" ? "opacity-0" : ""}`}
          onLoad={() => setImageState("loaded")}
          onError={() => setImageState("failed")}
        />
      )}
    </div>
  );
}

function formatDateTime(value: string) {
  return new Intl.DateTimeFormat("vi-VN", {
    timeZone: "Asia/Ho_Chi_Minh",
    dateStyle: "medium",
    timeStyle: "short",
  }).format(new Date(value));
}
