import { useEffect, useId, useRef } from "react";
import type { LoginSession } from "@teachmate/auth";
import { Button } from "@teachmate/ui";
import { AlertIcon, ChartIcon, CheckIcon, LockIcon } from "./icons";
import { useQuestionUsageStatistics } from "./useQuestionUsageStatistics";

const numberFormat = new Intl.NumberFormat("vi-VN");

export function QuestionUsageStatisticsPanel({
  baseUrl,
  session,
  workspaceId,
  questionId,
  version,
  history = false,
  focusOnOpen = false,
}: {
  baseUrl: string;
  session: LoginSession;
  workspaceId: string;
  questionId: string;
  version: number;
  history?: boolean;
  focusOnOpen?: boolean;
}) {
  const heading = useId();
  const panel = useRef<HTMLElement>(null);
  const Heading = history ? "h5" : "h3";
  useEffect(() => {
    if (focusOnOpen) {
      panel.current?.focus({ preventScroll: true });
      panel.current?.scrollIntoView({ block: "center" });
    }
  }, [focusOnOpen]);
  const { result, retry, retrying } = useQuestionUsageStatistics(
    baseUrl,
    session,
    workspaceId,
    questionId,
    version,
  );
  return (
    <section
      aria-labelledby={heading}
      ref={panel}
      tabIndex={history ? -1 : undefined}
      className="border-line bg-app focus-visible:outline-brand mt-5 min-w-0 scroll-mt-20 space-y-3 rounded-xl border p-3 focus-visible:outline-2 focus-visible:outline-offset-2 sm:p-4"
    >
      <Heading
        id={heading}
        className="text-ink flex flex-wrap items-center gap-2 text-sm font-bold"
      >
        <ChartIcon className="text-brand size-4 shrink-0" />
        Thống kê sử dụng
        <span className="bg-brand-soft text-ink rounded-full px-2 py-0.5 text-xs">v{version}</span>
      </Heading>
      {result.kind === "loading" && (
        <p role="status" className="text-muted text-sm">
          Đang tải thống kê…
        </p>
      )}
      {result.kind === "denied" && (
        <p role="alert" className="text-muted flex items-start gap-2 text-sm">
          <LockIcon className="size-4 shrink-0" />
          Thống kê phiên bản này không khả dụng với bạn.
        </p>
      )}
      {result.kind === "expired" && (
        <p role="alert" className="text-muted flex items-start gap-2 text-sm">
          <LockIcon className="size-4 shrink-0" />
          Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.
        </p>
      )}
      {(result.kind === "error" || retrying) && (
        <div className="flex flex-wrap items-center gap-2">
          {result.kind === "error" && (
            <p role="alert" className="text-danger flex min-w-0 items-start gap-2 text-sm">
              <AlertIcon className="size-4 shrink-0" />
              Không thể tải thống kê.
            </p>
          )}
          <Button
            type="button"
            disabled={retrying}
            className="border-line bg-paper text-ink enabled:hover:border-brand enabled:hover:bg-brand-soft focus-visible:outline-brand min-h-10 max-w-full cursor-pointer rounded-lg border px-3 py-2 text-sm font-semibold focus-visible:outline-2 focus-visible:outline-offset-2 enabled:active:brightness-95 disabled:cursor-not-allowed disabled:opacity-60"
            onClick={retry}
          >
            {retrying ? "Đang tải lại…" : "Thử tải lại thống kê"}
          </Button>
        </div>
      )}
      {result.kind === "ready" && (
        <>
          <dl className="grid min-w-0 gap-2 sm:grid-cols-3">
            <UsageCount
              label="Lượt dùng"
              detail="Bản phát hành đề"
              count={result.statistics.usageCount}
            />
            <UsageCount
              label="Lượt hiển thị"
              detail="Bài làm đã mở câu"
              count={result.statistics.exposureCount}
            />
            <UsageCount
              label="Lượt trả lời"
              detail="Bài nộp có đáp án"
              count={result.statistics.answeredCount}
            />
          </dl>
          {Object.values(result.statistics).every((count) => count === 0) && (
            <p className="text-muted flex items-start gap-2 text-sm">
              <CheckIcon className="size-4 shrink-0" />
              Chưa ghi nhận hoạt động cho phiên bản này.
            </p>
          )}
          {result.statistics.usageCount > 0 &&
            result.statistics.exposureCount === 0 &&
            result.statistics.answeredCount === 0 && (
              <p className="text-muted text-sm">
                Chưa có dữ liệu ghi nhận mở câu hoặc nộp bài cho phiên bản này.
              </p>
            )}
        </>
      )}
    </section>
  );
}

function UsageCount({ label, detail, count }: { label: string; detail: string; count: number }) {
  return (
    <div className="border-line bg-paper min-w-0 rounded-lg border px-3 py-2">
      <dt className="text-muted wrap-anywhere text-xs font-semibold">{label}</dt>
      <dd className="text-ink wrap-anywhere mt-1 text-xl font-bold tabular-nums">
        {numberFormat.format(count)}
      </dd>
      <dd className="text-muted wrap-anywhere text-xs">{detail}</dd>
    </div>
  );
}
