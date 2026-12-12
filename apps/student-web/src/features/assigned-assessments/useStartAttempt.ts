import { useEffect, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { useNavigate } from "react-router-dom";
import type { LoginSession } from "@teachmate/auth";
import { assignedAssessmentApi } from "./api";

const errorMessages = {
  limit: "Bạn đã dùng hết số lượt làm bài.",
  window: "Bài chưa mở hoặc đã đóng.",
  gone: "Bài không còn khả dụng với bạn.",
  consent: "Cần người giám hộ xác nhận trước khi bắt đầu làm bài.",
  denied: "Bạn không có quyền làm bài này.",
  network: "Không thể bắt đầu bài làm. Vui lòng thử lại.",
} as const;

type ErrorKind = keyof typeof errorMessages;
type StartState =
  | { kind: "idle" }
  | { kind: "pending"; assignmentId: string }
  | { kind: "error"; assignmentId: string; message: string; consentRequired?: boolean };

function startError(error: unknown): ErrorKind {
  if (error instanceof ApiError) {
    if (error.status === 403 && error.code === "GUARDIAN_CONSENT_REQUIRED") return "consent";
    if (error.status === 403) return "denied";
    if (error.status === 404) return "gone";
    if (error.status === 409 && error.code === "ATTEMPT_LIMIT_EXCEEDED") return "limit";
    if (error.status === 409 && error.code === "ATTEMPT_WINDOW_CLOSED") return "window";
  }
  return "network";
}

export function useStartAttempt(
  session: LoginSession,
  tenantId: string | undefined,
  refresh: () => void,
) {
  const navigate = useNavigate();
  const pending = useRef<AbortController | null>(null);
  const [state, setState] = useState<StartState>({ kind: "idle" });

  useEffect(() => () => pending.current?.abort(), []);

  async function start(assignmentId: string) {
    if (!tenantId || pending.current) return;
    const controller = new AbortController();
    pending.current = controller;
    setState({ kind: "pending", assignmentId });
    try {
      const attempt = await assignedAssessmentApi(session, tenantId).start(
        assignmentId,
        controller.signal,
      );
      if (!controller.signal.aborted)
        void navigate(`/attempts/${encodeURIComponent(attempt.attemptId)}`);
    } catch (error: unknown) {
      if (controller.signal.aborted) return;
      const kind = startError(error);
      setState({
        kind: "error",
        assignmentId,
        message: errorMessages[kind],
        consentRequired: kind === "consent",
      });
      if (kind === "limit" || kind === "window" || kind === "gone") refresh();
    } finally {
      pending.current = null;
    }
  }

  return {
    state,
    start,
    clearError: () =>
      setState((current) => (current.kind === "error" ? { kind: "idle" } : current)),
  };
}
