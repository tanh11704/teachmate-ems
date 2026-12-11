import { useEffect, useId, useRef, useState } from "react";
import { Button } from "@teachmate/ui";
import { useQuestionHandover, type HandoverAction } from "./useQuestionHandover";

type Props = Parameters<typeof useQuestionHandover>[0] & {
  canArchive: boolean;
  disabled: boolean;
};

const actionNames = {
  transfer: "Bàn giao quyền sửa",
  archive: "Lưu trữ thay tác giả",
};

const buttonStates =
  "focus-visible:ring-brand cursor-pointer rounded-lg px-3 py-2 text-sm font-semibold focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:outline-none enabled:active:scale-[.98] disabled:cursor-not-allowed disabled:opacity-50";
const primaryButton = `${buttonStates} bg-brand text-white enabled:hover:brightness-110`;
const secondaryButton = `${buttonStates} border-line bg-paper enabled:hover:border-brand enabled:hover:text-brand border`;

export function HandoverIcon() {
  return (
    <svg aria-hidden="true" className="size-5 shrink-0" fill="none" viewBox="0 0 24 24">
      <path
        d="M4 7h15m-4-4 4 4-4 4M20 17H5m4-4-4 4 4 4"
        stroke="currentColor"
        strokeLinecap="round"
        strokeLinejoin="round"
        strokeWidth="1.75"
      />
    </svg>
  );
}

export function QuestionHandoverActions({ canArchive, disabled, ...options }: Props) {
  const handover = useQuestionHandover(options);
  const [reason, setReason] = useState("");
  const [recipient, setRecipient] = useState("");
  const id = useId();
  const section = useRef<HTMLElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const previousAction = useRef<HandoverAction | null>(null);
  const action = handover.action;
  const reasonLength = reason.trim().length;

  useEffect(() => {
    if (action) heading.current?.focus();
    else
      section.current
        ?.querySelector<HTMLButtonElement>(`[data-handover-action="${previousAction.current}"]`)
        ?.focus();
  }, [action]);

  function start(action: HandoverAction) {
    previousAction.current = action;
    setReason("");
    setRecipient("");
    void handover.open(action);
  }

  return (
    <section
      ref={section}
      aria-labelledby={`${id}-heading`}
      className="border-line bg-brand-soft/40 mt-4 min-w-0 rounded-xl border p-4"
    >
      <h3
        id={`${id}-heading`}
        ref={heading}
        tabIndex={-1}
        className="text-brand flex items-center gap-2 font-bold outline-none"
      >
        <HandoverIcon />
        {action ? actionNames[action] : "Xử lý câu hỏi của tác giả đã rời"}
      </h3>
      {action ? (
        <form
          className="mt-3 grid min-w-0 gap-3"
          aria-busy={handover.pending || handover.loading}
          onSubmit={(event) => {
            event.preventDefault();
            if (reasonLength > 0 && reasonLength <= 500 && (action === "archive" || recipient)) {
              void handover.submit(reason, recipient);
            }
          }}
        >
          {action === "transfer" && (
            <div className="grid min-w-0 gap-1.5">
              {handover.loading ? (
                <p role="status" className="text-muted text-sm">
                  Đang tải danh sách người nhận…
                </p>
              ) : handover.recipients?.length ? (
                <>
                  <label htmlFor={`${id}-recipient`} className="text-sm font-semibold">
                    Người nhận bàn giao
                  </label>
                  <select
                    id={`${id}-recipient`}
                    required
                    value={recipient}
                    onChange={(event) => setRecipient(event.target.value)}
                    disabled={disabled || handover.pending || handover.needsRefresh}
                    className="border-line bg-paper focus-visible:ring-brand w-full min-w-0 rounded-lg border p-2.5 text-sm focus-visible:outline-none focus-visible:ring-2 enabled:cursor-pointer disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    <option value="">Chọn thành viên</option>
                    {handover.recipients.map((account) => (
                      <option key={account.accountId} value={account.accountId}>
                        {account.displayName
                          ? `${account.displayName} (${account.email})`
                          : account.email}
                      </option>
                    ))}
                  </select>
                </>
              ) : handover.recipients ? (
                <p role="status" className="text-muted text-sm">
                  Chưa có thành viên đang hoạt động có quyền soạn câu hỏi.
                </p>
              ) : null}
            </div>
          )}
          <div className="grid min-w-0 gap-1.5">
            <label htmlFor={`${id}-reason`} className="text-sm font-semibold">
              Lý do
            </label>
            <textarea
              id={`${id}-reason`}
              rows={3}
              required
              aria-describedby={`${id}-reason-length`}
              aria-invalid={reasonLength > 500}
              placeholder={
                action === "transfer"
                  ? "Ví dụ: Bàn giao ngân hàng câu hỏi Toán"
                  : "Ví dụ: Câu hỏi thuộc chương trình cũ"
              }
              value={reason}
              onChange={(event) => setReason(event.target.value)}
              disabled={disabled || handover.pending || handover.needsRefresh}
              className="border-line bg-paper focus-visible:ring-brand w-full min-w-0 rounded-lg border p-2.5 text-sm focus-visible:outline-none focus-visible:ring-2 disabled:cursor-not-allowed disabled:opacity-60"
            />
            <p
              id={`${id}-reason-length`}
              className={reasonLength > 500 ? "text-sm text-red-700" : "text-muted text-sm"}
            >
              {reasonLength}/500 ký tự
            </p>
          </div>
          {handover.error && (
            <p role="alert" className="break-words text-sm text-red-700">
              {handover.error}
            </p>
          )}
          <div className="grid min-w-0 gap-2 sm:flex sm:flex-wrap">
            {handover.needsRefresh ? (
              <Button
                type="button"
                disabled={handover.pending}
                onClick={() => void handover.refresh()}
                className={secondaryButton}
              >
                {handover.pending ? "Đang tải…" : "Tải lại câu hỏi"}
              </Button>
            ) : action === "transfer" &&
              handover.error &&
              !handover.recipients &&
              !handover.loading ? (
              <Button
                type="button"
                onClick={() => void handover.open("transfer")}
                className={secondaryButton}
              >
                Tải lại người nhận
              </Button>
            ) : (
              <Button
                type="submit"
                disabled={
                  disabled ||
                  handover.pending ||
                  handover.loading ||
                  !reasonLength ||
                  reasonLength > 500 ||
                  (action === "transfer" && !recipient)
                }
                className={primaryButton}
              >
                {handover.pending
                  ? "Đang xử lý…"
                  : action === "transfer"
                    ? "Xác nhận bàn giao"
                    : "Xác nhận lưu trữ"}
              </Button>
            )}
            <Button
              type="button"
              disabled={handover.pending || handover.loading}
              onClick={handover.close}
              className={secondaryButton}
            >
              Hủy
            </Button>
          </div>
        </form>
      ) : (
        <div className="mt-3 grid min-w-0 gap-2 sm:flex sm:flex-wrap">
          <Button
            data-handover-action="transfer"
            type="button"
            disabled={disabled}
            onClick={() => start("transfer")}
            className={primaryButton}
          >
            {actionNames.transfer}
          </Button>
          {canArchive && (
            <Button
              data-handover-action="archive"
              type="button"
              disabled={disabled}
              onClick={() => start("archive")}
              className={secondaryButton}
            >
              {actionNames.archive}
            </Button>
          )}
        </div>
      )}
    </section>
  );
}
