import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { useEffect, useEffectEvent, useMemo, useRef, useState } from "react";
import { resultsApi, type QuestionFeedbackCategory, type StudentQuestionFeedback } from "./api";

export type SubmitFeedbackState =
  | { kind: "idle" }
  | { kind: "pending" }
  | { kind: "success"; feedback: StudentQuestionFeedback }
  | { kind: "error"; message: string; fieldErrors: Record<string, string> };

export function useQuestionFeedback(
  session: LoginSession,
  tenantId: string,
  attemptId: string,
  enabled: boolean,
) {
  const requestKey = `${session.user.id}:${tenantId}:${attemptId}:${enabled}`;
  const [byQuestion, setByQuestion] = useState<{
    key: string;
    items: Record<string, StudentQuestionFeedback>;
  }>({ key: "", items: {} });
  const [submitState, setSubmitState] = useState<SubmitFeedbackState>({ kind: "idle" });
  const pending = useRef<AbortController | null>(null);

  const loadFeedback = useEffectEvent((signal: AbortSignal) =>
    resultsApi(session, tenantId).listQuestionFeedback(attemptId, signal),
  );

  useEffect(() => {
    if (!enabled) return;
    const controller = new AbortController();
    void loadFeedback(AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)])).then(
      (data) => {
        if (controller.signal.aborted) return;
        const map: Record<string, StudentQuestionFeedback> = {};
        for (const item of data.feedback) {
          map[item.questionId] = item;
        }
        setByQuestion({ key: requestKey, items: map });
      },
      () => {
        // Non-blocking: if list fails, keep existing map empty so result view remains usable.
      },
    );
    return () => controller.abort();
  }, [enabled, requestKey]);

  useEffect(() => () => pending.current?.abort(), []);

  const feedbackByQuestion = useMemo(
    () => (byQuestion.key === requestKey ? byQuestion.items : {}),
    [byQuestion, requestKey],
  );

  async function submit(
    questionId: string,
    category: QuestionFeedbackCategory | "",
    comment: string,
  ): Promise<boolean> {
    if (pending.current) return false;
    const fieldErrors: Record<string, string> = {};
    if (!category) {
      fieldErrors.category = "Vui lòng chọn loại phản hồi.";
    }
    const trimmed = comment.trim();
    if (!trimmed) {
      fieldErrors.comment = "Vui lòng nhập nội dung phản hồi từ 1 đến 1000 ký tự.";
    }
    if (Object.keys(fieldErrors).length > 0 || !category) {
      setSubmitState({
        kind: "error",
        message: "Vui lòng kiểm tra thông tin phản hồi.",
        fieldErrors,
      });
      return false;
    }

    const controller = new AbortController();
    pending.current = controller;
    setSubmitState({ kind: "pending" });
    try {
      const saved = await resultsApi(session, tenantId).submitQuestionFeedback(
        attemptId,
        questionId,
        { category, comment: trimmed },
        AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)]),
      );
      if (controller.signal.aborted) return false;
      setByQuestion((previous) => ({
        key: requestKey,
        items: {
          ...(previous.key === requestKey ? previous.items : {}),
          [saved.questionId]: saved,
        },
      }));
      setSubmitState({ kind: "success", feedback: saved });
      return true;
    } catch (error) {
      if (controller.signal.aborted) return false;
      setSubmitState(toSubmitError(error));
      return false;
    } finally {
      if (pending.current === controller) pending.current = null;
    }
  }

  return {
    feedbackByQuestion,
    submitState,
    submit,
    resetSubmitState: () => setSubmitState({ kind: "idle" }),
  };
}

function toSubmitError(error: unknown): SubmitFeedbackState {
  if (!(error instanceof ApiError)) {
    return {
      kind: "error",
      message: "Không thể gửi phản hồi. Vui lòng thử lại.",
      fieldErrors: {},
    };
  }
  const fieldErrors: Record<string, string> = {};
  for (const item of error.fieldErrors) {
    const key = item.field.replace(/^\//, "");
    if (key) fieldErrors[key] = item.message;
  }
  return {
    kind: "error",
    message: error.message || "Không thể gửi phản hồi. Vui lòng thử lại.",
    fieldErrors,
  };
}
