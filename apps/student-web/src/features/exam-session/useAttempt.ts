import { useEffect, useEffectEvent, useMemo, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { examSessionApi, type StudentAttempt } from "./api";

type AttemptResult =
  | { kind: "ready"; attempt: StudentAttempt; monotonicDeadline: number }
  | { kind: "notFound" | "denied" | "error" };

function readMonotonicDeadline(attempt: StudentAttempt) {
  const remaining =
    attempt.status === "EXPIRED"
      ? 0
      : Date.parse(attempt.deadline) - Date.parse(attempt.serverTime);
  return Number.isFinite(remaining) ? performance.now() + Math.max(0, remaining) : null;
}

export function useAttempt(session: LoginSession, tenantId: string, attemptId: string) {
  const [revision, setRevision] = useState(0);
  const api = useMemo(() => examSessionApi(session, tenantId), [session, tenantId]);
  const request = useMemo(
    () => ({ accountId: session.user.id, tenantId, attemptId, revision }),
    [session.user.id, tenantId, attemptId, revision],
  );
  const load = useEffectEvent((id: string, signal: AbortSignal) => api.get(id, signal));
  const [settled, setSettled] = useState<{ request: typeof request; result: AttemptResult }>();

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    let ready = false;
    let clockRequest: AbortController | undefined;
    void load(request.attemptId, signal).then(
      (attempt) => {
        if (signal.aborted) return;
        const monotonicDeadline = readMonotonicDeadline(attempt);
        if (monotonicDeadline === null) {
          setSettled({ request, result: { kind: "error" } });
          return;
        }
        ready = true;
        setSettled({ request, result: { kind: "ready", attempt, monotonicDeadline } });
      },
      (error: unknown) => {
        if (signal.aborted) return;
        const status = error instanceof ApiError ? error.status : null;
        const kind = status === 404 ? "notFound" : status === 403 ? "denied" : "error";
        setSettled({ request, result: { kind } });
      },
    );

    function syncClock() {
      if (!ready || document.visibilityState !== "visible") return;
      clockRequest?.abort();
      const next = new AbortController();
      clockRequest = next;
      void load(request.attemptId, next.signal).then(
        (attempt) => {
          if (next.signal.aborted) return;
          const monotonicDeadline = readMonotonicDeadline(attempt);
          if (monotonicDeadline === null) return;
          setSettled((current) =>
            current?.request === request && current.result.kind === "ready"
              ? { request, result: { ...current.result, monotonicDeadline } }
              : current,
          );
        },
        () => {
          /* Keep the current estimate until the next successful sync. */
        },
      );
    }

    document.addEventListener("visibilitychange", syncClock);
    window.addEventListener("pageshow", syncClock);
    window.addEventListener("online", syncClock);
    return () => {
      controller.abort();
      clockRequest?.abort();
      document.removeEventListener("visibilitychange", syncClock);
      window.removeEventListener("pageshow", syncClock);
      window.removeEventListener("online", syncClock);
    };
  }, [request]);

  return {
    api,
    result: settled?.request === request ? settled.result : { kind: "loading" as const },
    retry: () => setRevision((current) => current + 1),
  };
}
