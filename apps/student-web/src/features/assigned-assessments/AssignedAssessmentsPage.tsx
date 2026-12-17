import { useId, useRef, useState, type KeyboardEvent } from "react";
import type { LoginSession } from "@teachmate/auth";
import { useAuthSession } from "@teachmate/auth/react";
import { Button } from "@teachmate/ui";
import { attemptMembership } from "../exam-session/membership";
import type { AssignmentFilter } from "./api";
import { AssignmentCard } from "./AssignmentCard";
import { assignedAssessmentAssets } from "./assets";
import { ClipboardIcon, EmptyIcon } from "./icons";
import { useAssignedAssessments } from "./useAssignedAssessments";
import { useStartAttempt } from "./useStartAttempt";

const tabs = [
  { filter: "OPEN", label: "Đang mở" },
  { filter: "UPCOMING", label: "Sắp mở" },
  { filter: "DONE", label: "Đã làm / Đã kết thúc" },
] as const;

const emptyTitle: Record<AssignmentFilter, string> = {
  OPEN: "Hiện chưa có bài nào đang mở",
  UPCOMING: "Chưa có bài nào sắp mở",
  DONE: "Chưa có bài đã làm hoặc đã kết thúc",
};

const actionClass =
  "border-line bg-paper text-ink enabled:hover:border-brand enabled:hover:bg-brand-soft enabled:active:brightness-95 focus-visible:outline-ink min-h-11 cursor-pointer rounded-lg border px-3 py-2 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 disabled:cursor-not-allowed disabled:opacity-50";

export function AssignedAssessmentsPage() {
  const session = useAuthSession()?.session;
  const memberships = session?.user.memberships.filter(
    (item) => item.roles.includes("STUDENT") && item.permissions.includes("ASSESSMENT_READ"),
  );
  const membership =
    memberships?.find((item) => item.permissions.includes("ASSESSMENT_TAKE")) ?? memberships?.[0];
  if (!session || !membership)
    return (
      <p
        className="border-danger bg-danger-soft w-full max-w-5xl rounded-xl border p-5"
        role="alert"
      >
        Bạn cần tư cách học sinh đang hoạt động để xem bài được giao.
      </p>
    );
  const taker = attemptMembership(session);
  return (
    <AssignedAssessmentsContent
      key={`${session.user.id}:${membership.workspaceId}:${taker?.workspaceId}`}
      session={session}
      tenantId={membership.workspaceId}
      takeTenantId={taker?.workspaceId}
    />
  );
}

export function AssignedAssessmentsContent({
  session,
  tenantId,
  takeTenantId,
}: {
  session: LoginSession;
  tenantId: string;
  takeTenantId?: string;
}) {
  const { filter, page, result, pagination, selectFilter, selectPage, refresh } =
    useAssignedAssessments(session, tenantId);
  const { state: startState, start, clearError } = useStartAttempt(session, takeTenantId, refresh);
  const pending = startState.kind === "pending";
  const error = startState.kind === "error" ? startState : null;
  const showPanelError =
    error &&
    (result.kind !== "ready" ||
      !result.data.items.some(({ assignmentId }) => assignmentId === error.assignmentId));
  const prefix = useId();
  const titleId = `${prefix}-title`;
  const panelId = `${prefix}-panel`;
  const tablist = useRef<HTMLDivElement>(null);

  function changeFilter(next: AssignmentFilter) {
    if (next !== filter) clearError();
    selectFilter(next);
  }

  function changePage(next: number) {
    clearError();
    selectPage(next);
  }

  function onTabKey(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    let nextIndex: number;
    switch (event.key) {
      case "ArrowLeft":
        nextIndex = (index + tabs.length - 1) % tabs.length;
        break;
      case "ArrowRight":
        nextIndex = (index + 1) % tabs.length;
        break;
      case "Home":
        nextIndex = 0;
        break;
      case "End":
        nextIndex = tabs.length - 1;
        break;
      default:
        return;
    }
    event.preventDefault();
    changeFilter(tabs[nextIndex].filter);
    tablist.current?.querySelectorAll<HTMLButtonElement>('[role="tab"]')[nextIndex]?.focus();
  }

  return (
    <section className="w-full min-w-0 max-w-5xl space-y-5 self-start" aria-labelledby={titleId}>
      <header className="border-line bg-paper grid min-w-0 gap-4 rounded-2xl border p-5 sm:grid-cols-[minmax(0,1fr)_160px] sm:items-center sm:p-6">
        <div className="min-w-0 space-y-2">
          <span className="text-ink inline-flex items-center gap-2 text-sm font-semibold">
            <ClipboardIcon /> Bài được giao
          </span>
          <h1 className="text-3xl font-bold" id={titleId}>
            Bài tập của bạn
          </h1>
          <p className="text-muted">
            Xem hạn chót, thời lượng và số lượt còn lại của các bài được giao.
          </p>
        </div>
        <HeroIllustration />
      </header>
      <div
        ref={tablist}
        role="tablist"
        aria-label="Lọc bài được giao"
        className="grid grid-cols-3 gap-2"
      >
        {tabs.map((tab, index) => {
          const selected = filter === tab.filter;
          return (
            <Button
              key={tab.filter}
              id={`${prefix}-${tab.filter}`}
              type="button"
              role="tab"
              aria-selected={selected}
              aria-controls={panelId}
              tabIndex={selected ? 0 : -1}
              onClick={() => changeFilter(tab.filter)}
              onKeyDown={(event) => onTabKey(event, index)}
              className={`focus-visible:outline-ink wrap-anywhere min-h-11 w-full min-w-0 cursor-pointer rounded-lg border px-2 py-2 text-sm font-semibold leading-snug focus-visible:outline-2 focus-visible:outline-offset-2 active:brightness-90 ${
                selected
                  ? "border-brand bg-brand text-white hover:brightness-95"
                  : "border-line bg-paper text-ink hover:border-brand hover:bg-brand-soft"
              }`}
            >
              {tab.label}
            </Button>
          );
        })}
      </div>
      <div
        id={panelId}
        role="tabpanel"
        aria-labelledby={`${prefix}-${filter}`}
        tabIndex={0}
        className="focus-visible:outline-ink min-w-0 space-y-3 rounded-xl focus-visible:outline-2 focus-visible:outline-offset-4"
      >
        {pending && (
          <span className="sr-only" role="status">
            Đang bắt đầu bài làm…
          </span>
        )}
        {showPanelError && (
          <p
            role="alert"
            className="border-danger bg-danger-soft wrap-anywhere rounded-lg border p-3 text-sm"
          >
            {error.message}
          </p>
        )}
        {result.kind === "loading" && <LoadingCards />}
        {(result.kind === "error" || result.kind === "denied") && (
          <div className="border-danger bg-danger-soft space-y-3 rounded-xl border p-5">
            <p role="alert">
              {result.kind === "denied"
                ? "Bạn không có quyền xem bài được giao. Vui lòng kiểm tra tư cách học sinh."
                : "Không thể tải danh sách bài được giao. Vui lòng thử lại."}
            </p>
            {result.kind === "error" && (
              <Button type="button" className={actionClass} onClick={refresh}>
                Thử lại
              </Button>
            )}
          </div>
        )}
        {result.kind === "ready" &&
          (result.data.items.length === 0 ? (
            <EmptyAssignments filter={filter} />
          ) : (
            <ul className="grid min-w-0 gap-3 lg:grid-cols-2">
              {result.data.items.map((item) => (
                <li key={item.assignmentId} className="min-w-0">
                  <AssignmentCard
                    assignment={item}
                    onStart={takeTenantId ? () => void start(item.assignmentId) : undefined}
                    pending={pending && startState.assignmentId === item.assignmentId}
                    startDisabled={pending}
                    error={error?.assignmentId === item.assignmentId ? error.message : undefined}
                    consentRequired={
                      error?.assignmentId === item.assignmentId ? error.consentRequired : undefined
                    }
                  />
                </li>
              ))}
            </ul>
          ))}
        {pagination && (
          <nav
            aria-label="Phân trang bài được giao"
            className="grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] items-center gap-2"
          >
            <Button
              type="button"
              className={`${actionClass} w-full min-w-0 sm:w-auto sm:justify-self-start`}
              disabled={result.kind === "loading" || page === 0}
              onClick={() => changePage(page - 1)}
            >
              Trang trước
            </Button>
            <span className="text-muted text-center text-sm">
              Trang {page + 1}/{Math.max(pagination.totalPages, 1)}
            </span>
            <Button
              type="button"
              className={`${actionClass} w-full min-w-0 sm:w-auto sm:justify-self-end`}
              disabled={result.kind === "loading" || !pagination.hasNext}
              onClick={() => changePage(page + 1)}
            >
              Trang sau
            </Button>
          </nav>
        )}
        <p role="status" aria-live="polite" className="text-muted text-sm empty:sr-only">
          {result.kind === "ready" && result.data.totalItems > 0
            ? `${result.data.totalItems} bài được giao`
            : ""}
        </p>
      </div>
    </section>
  );
}

function EmptyAssignments({ filter }: { filter: AssignmentFilter }) {
  return (
    <div className="border-line bg-paper flex min-w-0 flex-col items-center gap-3 rounded-xl border px-5 py-8 text-center">
      <span className="bg-brand-soft grid h-11 w-11 place-items-center rounded-xl">
        <EmptyIcon />
      </span>
      <h2 className="text-lg font-semibold">{emptyTitle[filter]}</h2>
      {filter === "OPEN" && (
        <p className="text-muted">Khi giáo viên giao bài và đến giờ mở, bài sẽ hiện ở đây.</p>
      )}
    </div>
  );
}

function LoadingCards() {
  return (
    <div role="status" className="grid min-w-0 gap-3 lg:grid-cols-2">
      <span className="sr-only">Đang tải bài được giao…</span>
      {[0, 1].map((card) => (
        <div
          key={card}
          aria-hidden="true"
          className="border-line bg-paper min-w-0 animate-pulse space-y-4 rounded-xl border p-5 motion-reduce:animate-none"
        >
          <div className="bg-brand-soft h-5 w-20 rounded-full" />
          <div className="bg-app h-5 w-3/4 rounded" />
          <div className="grid grid-cols-3 gap-3">
            <div className="bg-app h-4 rounded" />
            <div className="bg-app h-4 rounded" />
            <div className="bg-app h-4 rounded" />
          </div>
        </div>
      ))}
    </div>
  );
}

function HeroIllustration() {
  const [imageState, setImageState] = useState<"loading" | "loaded" | "failed">("loading");
  return (
    <div
      aria-hidden="true"
      className="bg-brand-soft text-brand relative flex aspect-[3/2] w-full max-w-32 items-center justify-center overflow-hidden rounded-xl sm:max-w-40"
    >
      {imageState !== "loaded" && (
        <svg className="h-full w-full" viewBox="0 0 120 80" fill="none">
          <circle cx="66" cy="41" r="30" fill="currentColor" opacity=".09" />
          <path
            d="M34 59h52M90 22v12m-6-6h12M21 41h8"
            stroke="currentColor"
            opacity=".3"
            strokeLinecap="round"
          />
          <rect x="36" y="16" width="47" height="55" rx="7" fill="currentColor" opacity=".18" />
          <rect
            x="37"
            y="15"
            width="42"
            height="52"
            rx="6"
            fill="var(--paper)"
            stroke="currentColor"
            strokeWidth="2"
          />
          <rect
            x="48"
            y="10"
            width="20"
            height="12"
            rx="5"
            fill="var(--brand-soft)"
            stroke="currentColor"
            strokeWidth="2"
          />
          <path
            d="m45 34 3 3 5-6m4 4h13m-25 9 3 3 5-6m4 4h13m-25 9 3 3 5-6m4 4h13"
            stroke="currentColor"
            strokeWidth="2"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </svg>
      )}
      {imageState !== "failed" && (
        <img
          {...assignedAssessmentAssets.hero}
          className={`absolute inset-0 h-full w-full object-cover ${imageState === "loading" ? "opacity-0" : ""}`}
          onLoad={() => setImageState("loaded")}
          onError={() => setImageState("failed")}
        />
      )}
    </div>
  );
}
