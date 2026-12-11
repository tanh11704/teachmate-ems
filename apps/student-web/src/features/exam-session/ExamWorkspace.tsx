import { useEffect, useId, useRef } from "react";
import { Button } from "@teachmate/ui";
import { TimerIcon } from "../assigned-assessments/icons";
import { AnswerInput } from "./AnswerInput";
import { QUESTION_LABELS } from "./answers";
import type { StudentAttemptItem } from "./api";
import { AlertIcon, ArrowLeftIcon, ArrowRightIcon, CheckIcon } from "./icons";
import { QuestionContent } from "./QuestionContent";
import { QuestionNavigator } from "./QuestionNavigator";
import type { AnswerWorkspace } from "./useAnswerDrafts";

const pageAction =
  "focus-visible:outline-ink inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-lg border px-3 py-2 text-sm font-semibold disabled:opacity-45 sm:w-auto";
const saveTime = new Intl.DateTimeFormat("vi-VN", {
  timeZone: "Asia/Ho_Chi_Minh",
  hour: "2-digit",
  minute: "2-digit",
});

export function ExamWorkspace({
  items,
  workspace,
}: {
  items: StudentAttemptItem[];
  workspace: AnswerWorkspace;
}) {
  const titleId = useId();
  const title = useRef<HTMLHeadingElement>(null);
  const previousIndex = useRef(workspace.index);
  const { current, index, locked } = workspace;
  useEffect(() => {
    if (previousIndex.current !== index) {
      previousIndex.current = index;
      title.current?.focus();
    }
  }, [index]);

  if (!current) {
    return (
      <p className="border-line bg-paper text-muted rounded-xl border p-5" role="status">
        Đề này chưa có câu hỏi để hiển thị.
      </p>
    );
  }
  const state = workspace.drafts[current.questionId];
  const savedAt = state.saved ? saveTime.format(new Date(state.saved.updatedAt)) : null;

  return (
    <div className="grid min-w-0 gap-4 lg:grid-cols-[minmax(0,1fr)_288px] lg:items-start lg:gap-5">
      {locked && (
        <p
          className="border-attention bg-app text-ink col-span-full flex items-start gap-2 rounded-lg border px-4 py-3 text-sm font-semibold"
          role="alert"
        >
          <AlertIcon /> Bài làm đã hết giờ hoặc không còn nhận câu trả lời.
        </p>
      )}
      <article
        className="border-line bg-paper min-w-0 rounded-xl border p-4 sm:p-5"
        aria-labelledby={titleId}
      >
        <header className="border-line flex min-w-0 flex-wrap items-center gap-2 border-b pb-3">
          <h2
            aria-label={`Câu ${current.position} trên ${items.length}`}
            className="text-ink rounded-sm text-lg font-bold tabular-nums"
            id={titleId}
            ref={title}
            tabIndex={-1}
          >
            Câu {current.position}
            <span className="text-muted text-sm font-medium">/{items.length}</span>
          </h2>
          <span className="bg-brand-soft text-ink rounded-full px-2.5 py-1 text-xs font-semibold">
            {QUESTION_LABELS[current.type]}
          </span>
          {current.expectedTimeSeconds > 0 && (
            <span className="bg-app text-muted inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-xs font-medium tabular-nums">
              <TimerIcon /> {current.expectedTimeSeconds} giây dự kiến
            </span>
          )}
        </header>
        <div className="min-w-0 space-y-5 py-4">
          <div className="text-ink min-w-0 text-base leading-7">
            <QuestionContent content={current.content} />
          </div>
          <AnswerInput key={current.questionId} item={current} workspace={workspace} />
        </div>
        <footer className="border-line space-y-3 border-t pt-3">
          {!locked && current.type !== "ESSAY" && (
            <div className="min-w-0" role="status" aria-live="polite">
              {state.status === "saving" && (
                <p className="text-muted flex items-center gap-2 text-sm">
                  <span
                    aria-hidden="true"
                    className="border-brand size-4 shrink-0 rounded-full border-2 border-t-transparent motion-safe:animate-spin"
                  />
                  Đang lưu…
                </p>
              )}
              {state.status === "saved" && savedAt && (
                <p className="text-muted flex items-center gap-2 text-sm">
                  <CheckIcon /> Đã lưu lúc {savedAt}
                </p>
              )}
              {state.status === "dirty" && <p className="text-muted text-sm">Bản nháp chưa lưu</p>}
              {state.status === "error" && (
                <div className="bg-danger-soft flex flex-wrap items-center justify-between gap-1 rounded-lg px-3 py-2">
                  <div className="text-ink flex min-w-0 items-start gap-2 text-sm">
                    <AlertIcon />
                    <span className="wrap-anywhere min-w-0">
                      <strong className="block">Chưa lưu được câu trả lời</strong>
                      {state.error}
                    </span>
                  </div>
                  <Button
                    type="button"
                    className="action-link text-ink min-h-11 px-2 text-sm"
                    onClick={() => workspace.retry(current.questionId)}
                  >
                    Thử lại
                  </Button>
                </div>
              )}
            </div>
          )}
          <div className="grid min-w-0 grid-cols-2 gap-2 sm:flex sm:justify-between">
            <Button
              type="button"
              className={`${pageAction} border-line text-ink hover:border-brand enabled:hover:bg-brand-soft`}
              disabled={index === 0}
              onClick={() => workspace.goTo(index - 1)}
            >
              <ArrowLeftIcon /> Câu trước
            </Button>
            <Button
              type="button"
              className={`${pageAction} border-brand bg-brand text-ink enabled:hover:brightness-95`}
              disabled={index === items.length - 1}
              onClick={() => workspace.goTo(index + 1)}
            >
              Câu sau <ArrowRightIcon />
            </Button>
          </div>
        </footer>
      </article>
      <QuestionNavigator items={items} workspace={workspace} />
    </div>
  );
}
