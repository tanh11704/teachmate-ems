import { useLayoutEffect, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { ExamReviewApi, StudentAttempt } from "./api";

const WRITE_TIMEOUT_MS = 10_000;
type SaveFeedback = { status: "pending" } | { status: "error"; message: string };

async function withWriteTimeout<T>(
  controller: AbortController,
  request: (signal: AbortSignal) => Promise<T>,
) {
  const { signal } = controller;
  let rejectAbort!: (reason: unknown) => void;
  const aborted = new Promise<never>((_, reject) => {
    rejectAbort = reject;
  });
  const onAbort = () => rejectAbort(signal.reason);
  const timeout = window.setTimeout(() => controller.abort(), WRITE_TIMEOUT_MS);
  signal.addEventListener("abort", onAbort, { once: true });
  try {
    return await Promise.race([aborted, request(signal)]);
  } finally {
    window.clearTimeout(timeout);
    signal.removeEventListener("abort", onAbort);
  }
}

function failureMessage(failure: unknown, timedOut: boolean) {
  if (timedOut) return "Quá thời gian lưu. Vui lòng thử lại.";
  return failure instanceof ApiError
    ? failure.message
    : "Chưa lưu được thay đổi. Vui lòng thử lại.";
}

export function useAttemptReview(
  attempt: StudentAttempt,
  api: ExamReviewApi,
  locked: boolean,
  lock: () => void,
) {
  const [open, setLocalOpen] = useState(attempt.review?.open ?? false);
  const [flaggedQuestionIds, setFlaggedQuestionIds] = useState(
    attempt.review?.flaggedQuestionIds ?? [],
  );
  const [modeFeedback, setModeFeedback] = useState<SaveFeedback>();
  const [flagFeedback, setFlagFeedback] = useState<SaveFeedback & { questionId: string }>();
  const latest = useRef({ api, locked, lock });
  const reviewRequest = useRef<AbortController | undefined>(undefined);
  const flagRequest = useRef<AbortController | undefined>(undefined);
  const queuedOpen = useRef<boolean | undefined>(undefined);

  useLayoutEffect(() => {
    latest.current = { api, locked, lock };
  }, [api, locked, lock]);

  useLayoutEffect(
    () => () => {
      const currentReview = reviewRequest.current;
      const currentFlag = flagRequest.current;
      reviewRequest.current = undefined;
      flagRequest.current = undefined;
      queuedOpen.current = undefined;
      currentReview?.abort();
      currentFlag?.abort();
    },
    [],
  );

  function lockIfExpired(failure: unknown) {
    if (failure instanceof ApiError && failure.code === "ATTEMPT_NOT_IN_PROGRESS") {
      latest.current.locked = true;
      latest.current.lock();
    }
  }

  async function saveReviewMode() {
    if (reviewRequest.current) return;
    // Coalesce unsent toggles while keeping review writes in order.
    while (queuedOpen.current !== undefined && !latest.current.locked) {
      const target = queuedOpen.current;
      queuedOpen.current = undefined;
      const controller = new AbortController();
      reviewRequest.current = controller;
      try {
        await withWriteTimeout(controller, (signal) =>
          latest.current.api.setReviewOpen(attempt.attemptId, target, signal),
        );
        if (reviewRequest.current !== controller) return;
        if (queuedOpen.current === undefined || latest.current.locked) setModeFeedback(undefined);
      } catch (failure: unknown) {
        if (reviewRequest.current !== controller) return;
        lockIfExpired(failure);
        if (queuedOpen.current === undefined || latest.current.locked) {
          setModeFeedback({
            status: "error",
            message: failureMessage(failure, controller.signal.aborted),
          });
        }
      } finally {
        if (reviewRequest.current === controller) reviewRequest.current = undefined;
      }
    }
    queuedOpen.current = undefined;
  }

  function persistOpen(target: boolean) {
    if (latest.current.locked) return;
    queuedOpen.current = target;
    setModeFeedback({ status: "pending" });
    void saveReviewMode();
  }

  async function setFlag(questionId: string, flagged: boolean) {
    if (flagRequest.current || latest.current.locked) return;
    const controller = new AbortController();
    flagRequest.current = controller;
    setFlagFeedback({ status: "pending", questionId });
    try {
      const saved = await withWriteTimeout(controller, (signal) =>
        latest.current.api.setQuestionFlag(attempt.attemptId, questionId, flagged, signal),
      );
      if (flagRequest.current !== controller) return;
      setFlaggedQuestionIds(saved.flaggedQuestionIds);
      setFlagFeedback(undefined);
      return saved;
    } catch (failure: unknown) {
      if (flagRequest.current !== controller) return;
      lockIfExpired(failure);
      setFlagFeedback({
        status: "error",
        questionId,
        message: failureMessage(failure, controller.signal.aborted),
      });
    } finally {
      if (flagRequest.current === controller) flagRequest.current = undefined;
    }
  }

  return {
    open,
    flaggedQuestionIds,
    modeFeedback,
    flagFeedback,
    setOpen: (target: boolean) => {
      setLocalOpen(target);
      if (latest.current.locked) {
        queuedOpen.current = undefined;
        setModeFeedback(undefined);
      } else {
        persistOpen(target);
      }
    },
    retryMode: () => persistOpen(open),
    setFlag,
  };
}

export type ReviewWorkspace = ReturnType<typeof useAttemptReview>;
