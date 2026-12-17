import { useState } from "react";
import { AnimatePresence } from "framer-motion";
import { Button, ConfirmDialog } from "@teachmate/ui";
import { ClipboardIcon } from "../assigned-assessments/icons";
import { AlertIcon } from "./icons";
import type { useAttemptSubmission } from "./useAttemptSubmission";

const action =
  "min-h-11 w-full rounded-lg px-4 py-2 text-center text-sm font-semibold enabled:cursor-pointer enabled:active:brightness-95 focus-visible:outline-ink focus-visible:outline-2 focus-visible:outline-offset-2 disabled:opacity-50 sm:w-auto";

export function AttemptSubmitPanel({
  submission,
  confirm,
  setConfirm,
  locked,
  progress,
  prepare,
  reload,
}: {
  submission: ReturnType<typeof useAttemptSubmission>;
  confirm: boolean;
  setConfirm: (confirm: boolean) => void;
  locked: boolean;
  progress: string;
  prepare: () => Record<string, number> | null;
  reload: () => void;
}) {
  const [waitingForSaves, setWaitingForSaves] = useState(false);
  const { state, send } = submission;
  const pending = state.kind === "pending";
  const uncertain = state.kind === "uncertain";
  const needsReload = state.kind === "error" && state.reload;
  const message = uncertain
    ? "Chưa nhận được biên nhận. Hãy thử xác nhận lại để kiểm tra lần nộp vừa gửi."
    : state.kind === "error"
      ? state.message
      : waitingForSaves && !locked
        ? "Hãy đợi các câu đang lưu hoàn tất hoặc thử lưu lại câu báo lỗi, rồi nộp bài."
        : null;

  function checkAnswers() {
    const versions = prepare();
    setWaitingForSaves(versions === null);
    return versions;
  }

  if (locked && !pending && !uncertain && state.kind === "idle") return null;
  return (
    <section className="border-line bg-paper grid min-w-0 gap-3 rounded-xl border p-4 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center">
      <div className="min-w-0 space-y-1">
        {!locked && (
          <p className="text-ink flex items-center gap-2 text-sm font-semibold tabular-nums">
            <ClipboardIcon /> {progress}
          </p>
        )}
        {message && (
          <p role="alert" className="text-ink flex items-start gap-2 text-sm">
            <AlertIcon />
            <span className="wrap-anywhere min-w-0">{message}</span>
          </p>
        )}
        {pending && (
          <p role="status" className="text-muted text-sm">
            Đang gửi bài làm…
          </p>
        )}
      </div>
      <Button
        type="button"
        className={`${action} bg-brand text-white enabled:hover:brightness-95`}
        disabled={pending || (locked && !uncertain && !needsReload)}
        onClick={() => {
          if (needsReload) reload();
          else if (uncertain) void send();
          else if (checkAnswers()) setConfirm(true);
        }}
      >
        {needsReload
          ? "Tải lại bài làm"
          : uncertain
            ? "Thử xác nhận lại"
            : pending
              ? "Đang nộp…"
              : "Nộp bài"}
      </Button>
      <AnimatePresence>
        {confirm && (
          <ConfirmDialog
            title="Xác nhận nộp bài"
            description="Các câu trả lời đã lưu sẽ được chốt. Sau khi nộp, bạn sẽ nhận được biên nhận."
            confirmLabel="Xác nhận nộp"
            confirmDisabled={locked}
            buttonClassName="text-ink! min-h-11 enabled:cursor-pointer enabled:active:brightness-95 focus-visible:outline-ink focus-visible:outline-2 focus-visible:outline-offset-2"
            onCancel={() => setConfirm(false)}
            onConfirm={() => {
              const versions = checkAnswers();
              setConfirm(false);
              if (versions) void send(versions);
            }}
          />
        )}
      </AnimatePresence>
    </section>
  );
}
