import { useLayoutEffect, useMemo, useRef } from "react";
import type { LoginSession } from "@teachmate/auth";
import { examSessionApi, type StudentAttempt } from "../api";
import { createTelemetryBatcher } from "./batcher";
import { createCbtTelemetryRecorder, type CbtTelemetryRecorder } from "./recorder";

type ActiveTelemetry = {
  attemptId: string;
  tenantId: string;
  userId: string;
  api: ReturnType<typeof examSessionApi>;
  recorder: CbtTelemetryRecorder;
  close: (flush: boolean) => void;
};

export function useAttemptTelemetry(
  session: LoginSession,
  tenantId: string,
  attempt: StudentAttempt | null,
  { enabled = false }: { enabled?: boolean } = {},
): CbtTelemetryRecorder {
  const active = useRef<ActiveTelemetry | null>(null);

  useLayoutEffect(
    () => () => {
      active.current?.close(true);
      active.current = null;
    },
    [],
  );

  useLayoutEffect(() => {
    const current = active.current;
    if (!enabled || attempt?.status !== "IN_PROGRESS") {
      current?.close(false);
      active.current = null;
      return;
    }

    const { attemptId } = attempt;
    const userId = session.user.id;
    const api = examSessionApi(session, tenantId);
    if (
      current?.attemptId === attemptId &&
      current.tenantId === tenantId &&
      current.userId === userId
    ) {
      current.api = api;
      return;
    }
    current?.close(false);

    const batcher = createTelemetryBatcher({
      send: (events, options) => telemetry.api.sendTelemetryBatch(events, options),
    });
    const flush = () => batcher.flush({ keepalive: true });
    const onVisibilityChange = () => {
      if (document.visibilityState === "hidden") flush();
    };
    const telemetry: ActiveTelemetry = {
      attemptId,
      tenantId,
      userId,
      api,
      recorder: createCbtTelemetryRecorder({ attempt, emit: batcher.enqueue }),
      close(shouldFlush) {
        document.removeEventListener("visibilitychange", onVisibilityChange);
        window.removeEventListener("pagehide", flush);
        if (shouldFlush) flush();
        batcher.dispose();
      },
    };
    active.current = telemetry;
    document.addEventListener("visibilitychange", onVisibilityChange);
    window.addEventListener("pagehide", flush);
  }, [attempt, enabled, session, tenantId]);

  return useMemo(
    () => ({
      openQuestion: (questionId) => active.current?.recorder.openQuestion(questionId),
      answer: (questionId, value, statements) =>
        active.current?.recorder.answer(questionId, value, statements),
      toggleFlag: (questionId, flagged) => active.current?.recorder.toggleFlag(questionId, flagged),
      leaveQuestion: (questionId) => active.current?.recorder.leaveQuestion(questionId),
    }),
    [],
  );
}
