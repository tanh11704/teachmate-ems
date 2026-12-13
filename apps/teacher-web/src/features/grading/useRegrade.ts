import { ApiError } from "@teachmate/api-client";
import { useEffect, useRef, useState } from "react";
import type { AssignmentResultsApi, RegradePreview, RegradeReceipt } from "./api";
import { useResultResource } from "./useAssignmentResults";
import { extractFieldErrors } from "./useQuestionFeedback";

export type PreviewState =
  | { kind: "idle" }
  | { kind: "pending" }
  | { kind: "ready"; data: RegradePreview }
  | {
      kind: "forbidden" | "notFound" | "invalid" | "error";
      message: string;
      fieldErrors?: Record<string, string>;
    };

export type RegradeActionState =
  | { kind: "idle" }
  | { kind: "pending" }
  | { kind: "success"; receipt: RegradeReceipt }
  | {
      kind: "forbidden" | "notFound" | "conflict" | "invalid" | "error";
      message: string;
      fieldErrors?: Record<string, string>;
    };

export function useRegrade(
  api: AssignmentResultsApi | null,
  assessmentId: string,
  assignmentId: string,
  historyOpen: boolean,
  onRegraded: () => void,
) {
  const [previewState, setPreviewState] = useState<PreviewState>({ kind: "idle" });
  const [regradeState, setRegradeState] = useState<RegradeActionState>({ kind: "idle" });
  const previewPending = useRef<AbortController | null>(null);
  const submitPending = useRef<AbortController | null>(null);

  const history = useResultResource(
    `regrades:${assessmentId}:${assignmentId}`,
    historyOpen,
    api && ((signal) => api.listRegrades(assessmentId, assignmentId, signal)),
  );

  useEffect(
    () => () => {
      previewPending.current?.abort();
      submitPending.current?.abort();
    },
    [],
  );

  async function preview(questionId: string, correctedVersion: number) {
    if (!api || previewPending.current) return;
    if (!Number.isInteger(correctedVersion) || correctedVersion < 2) {
      setPreviewState({
        kind: "invalid",
        message: "Phiên bản đáp án mới phải là số nguyên lớn hơn phiên bản hiện tại.",
        fieldErrors: {
          correctedVersion: "Phiên bản đáp án mới phải là số nguyên lớn hơn 1.",
        },
      });
      return;
    }
    const controller = new AbortController();
    previewPending.current = controller;
    setPreviewState({ kind: "pending" });
    setRegradeState({ kind: "idle" });
    try {
      const data = await api.previewRegrade(
        assessmentId,
        assignmentId,
        { questionId, correctedVersion },
        AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)]),
      );
      if (controller.signal.aborted) return;
      setPreviewState({ kind: "ready", data });
    } catch (error) {
      if (controller.signal.aborted) return;
      setPreviewState(toPreviewError(error));
    } finally {
      if (previewPending.current === controller) previewPending.current = null;
    }
  }

  async function submitRegrade(questionId: string, correctedVersion: number, reason: string) {
    if (!api || submitPending.current) return;
    const trimmed = reason.trim();
    if (!trimmed || trimmed.length > 500) {
      setRegradeState({
        kind: "invalid",
        message: "Vui lòng nhập lý do chấm lại từ 1 đến 500 ký tự.",
        fieldErrors: { reason: "Vui lòng nhập lý do chấm lại từ 1 đến 500 ký tự." },
      });
      return;
    }
    const controller = new AbortController();
    submitPending.current = controller;
    setRegradeState({ kind: "pending" });
    try {
      const receipt = await api.regrade(
        assessmentId,
        assignmentId,
        { questionId, correctedVersion, reason: trimmed },
        AbortSignal.any([controller.signal, AbortSignal.timeout(15_000)]),
      );
      if (controller.signal.aborted) return;
      setRegradeState({ kind: "success", receipt });
      onRegraded();
      history.reload();
    } catch (error) {
      if (controller.signal.aborted) return;
      setRegradeState(toRegradeError(error));
    } finally {
      if (submitPending.current === controller) submitPending.current = null;
    }
  }

  function reset() {
    previewPending.current?.abort();
    submitPending.current?.abort();
    previewPending.current = null;
    submitPending.current = null;
    setPreviewState({ kind: "idle" });
    setRegradeState({ kind: "idle" });
  }

  return {
    previewState,
    regradeState,
    preview,
    submitRegrade,
    reset,
    historyState: history.state,
    reloadHistory: history.reload,
  };
}

function toPreviewError(error: unknown): PreviewState {
  if (!(error instanceof ApiError)) {
    return { kind: "error", message: "Không thể xem trước chấm lại. Vui lòng thử lại." };
  }
  const fieldErrors = extractFieldErrors(error);
  if (error.status === 403) {
    return { kind: "forbidden", message: "Bạn không có quyền chấm lại bài làm." };
  }
  if (error.status === 404) {
    return {
      kind: "notFound",
      message: error.message || "Không tìm thấy câu hỏi hoặc phiên bản đáp án.",
    };
  }
  if (error.status === 422) {
    return {
      kind: "invalid",
      message: error.message || "Phiên bản đáp án mới không hợp lệ.",
      fieldErrors,
    };
  }
  return {
    kind: "error",
    message: error.message || "Không thể xem trước chấm lại. Vui lòng thử lại.",
  };
}

function toRegradeError(error: unknown): RegradeActionState {
  if (!(error instanceof ApiError)) {
    return { kind: "error", message: "Không thể chấm lại bài làm. Vui lòng thử lại." };
  }
  const fieldErrors = extractFieldErrors(error);
  if (error.status === 403) {
    return { kind: "forbidden", message: "Bạn không có quyền chấm lại bài làm." };
  }
  if (error.status === 404) {
    return {
      kind: "notFound",
      message: error.message || "Không tìm thấy câu hỏi hoặc phiên bản đáp án.",
    };
  }
  if (error.status === 409) {
    return {
      kind: "conflict",
      message: error.message || "Không thể chấm lại do xung đột trạng thái.",
    };
  }
  if (error.status === 422) {
    return {
      kind: "invalid",
      message: error.message || "Vui lòng kiểm tra thông tin chấm lại.",
      fieldErrors,
    };
  }
  return {
    kind: "error",
    message: error.message || "Không thể chấm lại bài làm. Vui lòng thử lại.",
  };
}
