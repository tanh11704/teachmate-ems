import { ApiError } from "@teachmate/api-client";
import { useEffect, useRef, useState } from "react";
import type { AssignmentResultsApi } from "./api";
import { useResultResource } from "./useAssignmentResults";

export type DismissState =
  | { kind: "idle" }
  | { kind: "pending" }
  | { kind: "success"; message: string }
  | {
      kind: "forbidden" | "conflict" | "invalid" | "error";
      message: string;
      fieldErrors?: Record<string, string>;
    };

export function useQuestionFeedback(
  api: AssignmentResultsApi | null,
  assessmentId: string,
  assignmentId: string,
  expanded: boolean,
) {
  const list = useResultResource(
    `feedback:${assessmentId}:${assignmentId}`,
    expanded,
    api && ((signal) => api.listQuestionFeedback(assessmentId, assignmentId, signal)),
  );
  const [dismissState, setDismissState] = useState<DismissState>({ kind: "idle" });
  const pending = useRef<AbortController | null>(null);

  useEffect(() => () => pending.current?.abort(), []);

  async function dismiss(feedbackId: string, note: string | null): Promise<boolean> {
    if (!api || pending.current) return false;
    const trimmed = note?.trim() ?? "";
    if (trimmed.length > 500) {
      setDismissState({
        kind: "invalid",
        message: "Ghi chú được dài tối đa 500 ký tự.",
        fieldErrors: { note: "Ghi chú được dài tối đa 500 ký tự." },
      });
      return false;
    }
    const controller = new AbortController();
    pending.current = controller;
    setDismissState({ kind: "pending" });
    try {
      const updated = await api.dismissQuestionFeedback(
        assessmentId,
        assignmentId,
        feedbackId,
        trimmed ? trimmed : null,
        AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)]),
      );
      if (controller.signal.aborted) return false;
      list.update((current) => ({
        feedback: current.feedback.map((item) =>
          item.feedbackId === updated.feedbackId ? updated : item,
        ),
      }));
      setDismissState({ kind: "success", message: "Đã bỏ qua phản hồi." });
      return true;
    } catch (error) {
      if (controller.signal.aborted) return false;
      setDismissState(toDismissError(error));
      return false;
    } finally {
      if (pending.current === controller) pending.current = null;
    }
  }

  return {
    state: list.state,
    reload: list.reload,
    dismiss,
    dismissState,
    resetDismissState: () => setDismissState({ kind: "idle" }),
  };
}

function toDismissError(error: unknown): DismissState {
  if (!(error instanceof ApiError)) {
    return { kind: "error", message: "Không thể bỏ qua phản hồi. Vui lòng thử lại." };
  }
  const fieldErrors = extractFieldErrors(error);
  if (error.status === 403) {
    return { kind: "forbidden", message: "Bạn không có quyền bỏ qua phản hồi." };
  }
  if (error.status === 409) {
    return {
      kind: "conflict",
      message: error.message || "Phản hồi này đã được xử lý.",
    };
  }
  if (error.status === 422) {
    return {
      kind: "invalid",
      message: error.message || "Vui lòng kiểm tra ghi chú bỏ qua.",
      fieldErrors,
    };
  }
  if (error.status === 404) {
    return { kind: "error", message: error.message || "Không tìm thấy phản hồi câu hỏi." };
  }
  return {
    kind: "error",
    message: error.message || "Không thể bỏ qua phản hồi. Vui lòng thử lại.",
  };
}

export function extractFieldErrors(error: ApiError): Record<string, string> {
  const result: Record<string, string> = {};
  for (const item of error.fieldErrors) {
    const key = item.field.replace(/^\//, "");
    if (key) result[key] = item.message;
  }
  return result;
}
