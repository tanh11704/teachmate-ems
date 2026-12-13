import { Button, ConfirmDialog, CountedTextarea } from "@teachmate/ui";
import { AnimatePresence } from "framer-motion";
import { useState, type RefObject } from "react";
import { IconAlert, IconUsers } from "../assessments/ui/icons";
import { studentName, time } from "../assignments/assignmentLabels";
import type { QuestionFeedback } from "./api";
import {
  badgeClass,
  feedbackCategoryLabels,
  feedbackStatusBadges,
  resultAction,
} from "./resultLabels";
import type { DismissState } from "./useQuestionFeedback";
import type { useResultResource } from "./useAssignmentResults";

type FeedbackResourceState = ReturnType<
  typeof useResultResource<{ feedback: QuestionFeedback[] }>
>["state"];

type QuestionGroup = {
  questionId: string;
  position: number;
  items: QuestionFeedback[];
  openCount: number;
};

function groupFeedback(items: QuestionFeedback[]): QuestionGroup[] {
  const byQuestion = new Map<string, QuestionGroup>();
  for (const item of items) {
    const existing = byQuestion.get(item.questionId);
    if (existing) {
      existing.items.push(item);
      if (item.status === "OPEN") existing.openCount += 1;
    } else {
      byQuestion.set(item.questionId, {
        questionId: item.questionId,
        position: item.position,
        items: [item],
        openCount: item.status === "OPEN" ? 1 : 0,
      });
    }
  }
  return [...byQuestion.values()].sort((left, right) => left.position - right.position);
}

export function QuestionFeedbackSection({
  state,
  reload,
  canManage,
  dismiss,
  dismissState,
  resetDismissState,
  onOpenRegrade,
  fallbackFocusRef,
}: {
  state: FeedbackResourceState;
  reload: () => void;
  canManage: boolean;
  dismiss: (feedbackId: string, note: string | null) => Promise<boolean>;
  dismissState: DismissState;
  resetDismissState: () => void;
  onOpenRegrade: (target: { questionId: string; position: number }) => void;
  fallbackFocusRef: RefObject<HTMLButtonElement | null>;
}) {
  const [dismissing, setDismissing] = useState<QuestionFeedback | null>(null);
  const [note, setNote] = useState("");

  const items = state.kind === "ready" ? state.data.feedback : [];
  const openCount = items.filter((item) => item.status === "OPEN").length;
  const groups = groupFeedback(items);

  return (
    <section aria-label="Phản hồi câu hỏi" className="min-w-0 space-y-2.5">
      <div className="flex min-w-0 flex-wrap items-center gap-2">
        <IconAlert className="text-ink size-4 shrink-0" />
        <h3 className="text-ink text-sm font-bold">Phản hồi câu hỏi</h3>
        {state.kind === "ready" && items.length > 0 && (
          <span
            className={`${badgeClass} ${
              openCount > 0
                ? "border-attention/45 bg-attention/20 text-ink"
                : "border-line bg-paper text-muted"
            }`}
          >
            {openCount > 0 ? `${openCount} đang mở` : `${items.length} phản hồi`}
          </span>
        )}
      </div>

      {state.kind === "loading" && (
        <p role="status" className="text-muted text-sm">
          Đang tải phản hồi câu hỏi…
        </p>
      )}

      {state.kind === "forbidden" && (
        <div role="alert" className="blueprint-callout blueprint-callout-danger">
          <IconAlert className="size-4 shrink-0" />
          <span className="wrap-anywhere min-w-0 flex-1 basis-32">
            Bạn không có quyền xem phản hồi câu hỏi.
          </span>
        </div>
      )}

      {state.kind === "notFound" && (
        <div role="alert" className="blueprint-callout blueprint-callout-danger">
          <IconAlert className="size-4 shrink-0" />
          <span className="wrap-anywhere min-w-0 flex-1 basis-32">
            Không tìm thấy phản hồi câu hỏi.
          </span>
        </div>
      )}

      {state.kind === "error" && (
        <div role="alert" className="blueprint-callout blueprint-callout-danger">
          <IconAlert className="size-4 shrink-0" />
          <span className="wrap-anywhere min-w-0 flex-1 basis-32">
            Không tải được phản hồi câu hỏi. Vui lòng thử lại.
          </span>
          <Button type="button" className={`${resultAction} sm:w-auto`} onClick={reload}>
            Thử lại
          </Button>
        </div>
      )}

      {dismissState.kind === "success" && (
        <p role="status" className="blueprint-callout blueprint-callout-success">
          {dismissState.message}
        </p>
      )}

      {state.kind === "ready" &&
        (groups.length === 0 ? (
          <p className="text-muted flex min-w-0 items-center gap-2 px-1 py-2 text-sm">
            <IconUsers className="size-4 shrink-0" /> Chưa có phản hồi câu hỏi.
          </p>
        ) : (
          <ul aria-label="Danh sách phản hồi câu hỏi" className="grid min-w-0 gap-2.5">
            {groups.map((group) => (
              <li
                key={group.questionId}
                className="border-line bg-paper min-w-0 space-y-2.5 rounded-lg border p-3"
              >
                <div className="@min-[35rem]:grid-cols-[minmax(0,1fr)_auto] @min-[35rem]:items-center grid min-w-0 gap-2">
                  <div className="flex min-w-0 flex-wrap items-center gap-2">
                    <span className="text-ink text-sm font-bold">Câu {group.position}</span>
                    {group.openCount > 0 ? (
                      <span
                        className={`${badgeClass} border-attention/45 bg-attention/20 text-ink`}
                      >
                        {group.openCount} chờ xử lý
                      </span>
                    ) : (
                      <span className={`${badgeClass} border-line bg-app text-muted`}>
                        {group.items.length} phản hồi
                      </span>
                    )}
                  </div>
                  {canManage && (
                    <Button
                      type="button"
                      className={`${resultAction} assessment-button-primary @min-[35rem]:w-auto`}
                      onClick={() =>
                        onOpenRegrade({ questionId: group.questionId, position: group.position })
                      }
                    >
                      Xem trước chấm lại
                    </Button>
                  )}
                </div>

                <ul className="grid min-w-0 gap-2">
                  {group.items.map((item) => {
                    const statusBadge = feedbackStatusBadges[item.status];
                    const name = studentName(item.student?.displayName);
                    return (
                      <li
                        key={item.feedbackId}
                        className="border-line bg-app min-w-0 space-y-2 rounded-lg border p-2.5 text-sm"
                      >
                        <div className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1">
                          <span className="text-ink font-semibold">
                            {feedbackCategoryLabels[item.category]}
                          </span>
                          <span className={`${badgeClass} ${statusBadge.classes}`}>
                            {statusBadge.label}
                          </span>
                          <span className="text-muted wrap-anywhere text-xs">{name}</span>
                          <time
                            dateTime={item.createdAt}
                            className="text-muted text-xs tabular-nums"
                          >
                            {time(item.createdAt)}
                          </time>
                        </div>
                        <p className="text-ink wrap-anywhere whitespace-pre-wrap text-sm">
                          {item.comment}
                        </p>
                        {item.closeNote && (
                          <p className="text-muted wrap-anywhere text-xs">
                            Ghi chú: {item.closeNote}
                          </p>
                        )}
                        {canManage && item.status === "OPEN" && (
                          <div className="flex flex-wrap justify-end">
                            <Button
                              type="button"
                              className={`${resultAction} sm:w-auto`}
                              aria-label={`Bỏ qua phản hồi của ${name} ở Câu ${group.position}`}
                              onClick={() => {
                                resetDismissState();
                                setNote("");
                                setDismissing(item);
                              }}
                            >
                              Bỏ qua
                            </Button>
                          </div>
                        )}
                      </li>
                    );
                  })}
                </ul>
              </li>
            ))}
          </ul>
        ))}

      <AnimatePresence>
        {dismissing && (
          <ConfirmDialog
            key={dismissing.feedbackId}
            title={`Bỏ qua phản hồi Câu ${dismissing.position}?`}
            description="Phản hồi sẽ chuyển sang trạng thái Đã bỏ qua và điểm số của học sinh không thay đổi."
            confirmLabel="Xác nhận bỏ qua"
            pendingLabel="Đang bỏ qua…"
            busy={dismissState.kind === "pending"}
            buttonClassName="min-h-11 enabled:cursor-pointer focus-visible:outline-2 focus-visible:outline-offset-2"
            fallbackFocusRef={fallbackFocusRef}
            onCancel={() => {
              if (dismissState.kind !== "pending") {
                setDismissing(null);
                setNote("");
                resetDismissState();
              }
            }}
            onConfirm={() => {
              void dismiss(dismissing.feedbackId, note || null).then((ok) => {
                if (ok) {
                  setDismissing(null);
                  setNote("");
                }
              });
            }}
          >
            <div className="mt-4 space-y-3">
              <CountedTextarea
                label="Ghi chú nội bộ (không bắt buộc)"
                value={note}
                limit={500}
                disabled={dismissState.kind === "pending"}
                error={dismissState.kind === "invalid" ? dismissState.fieldErrors?.note : undefined}
                onChange={setNote}
              />
              {(dismissState.kind === "forbidden" ||
                dismissState.kind === "conflict" ||
                dismissState.kind === "error") && (
                <div role="alert" className="blueprint-callout blueprint-callout-danger">
                  <IconAlert className="size-4 shrink-0" />
                  <span className="wrap-anywhere min-w-0 flex-1">{dismissState.message}</span>
                </div>
              )}
            </div>
          </ConfirmDialog>
        )}
      </AnimatePresence>
    </section>
  );
}
