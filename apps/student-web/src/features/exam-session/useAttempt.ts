import { useEffect, useEffectEvent, useMemo, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { examSessionApi, type StudentAttempt } from "./api";

type AttemptResult =
  | {
      kind: "ready";
      attempt: StudentAttempt;
      monotonicDeadline: number;
      reconnectedAttempt?: StudentAttempt;
    }
  | { kind: "consentRequired"; message: string }
  | { kind: "notFound" | "denied" | "error" };

function readMonotonicDeadline(attempt: StudentAttempt) {
  const remaining =
    attempt.status !== "IN_PROGRESS"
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
    let readingReconnect = false;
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
        if (
          error instanceof ApiError &&
          error.status === 403 &&
          error.code === "GUARDIAN_CONSENT_REQUIRED"
        ) {
          setSettled({ request, result: { kind: "consentRequired", message: error.message } });
          return;
        }
        const status = error instanceof ApiError ? error.status : null;
        const kind = status === 404 ? "notFound" : status === 403 ? "denied" : "error";
        setSettled({ request, result: { kind } });
      },
    );

    function syncClock(event: Event) {
      const reconnecting = event.type === "online";
      if (!ready || (!reconnecting && (readingReconnect || document.visibilityState !== "visible")))
        return;
      clockRequest?.abort();
      const next = new AbortController();
      clockRequest = next;
      readingReconnect = reconnecting;
      const syncSignal = AbortSignal.any([next.signal, AbortSignal.timeout(10_000)]);
      void load(request.attemptId, syncSignal)
        .then(
          (attempt) => {
            if (syncSignal.aborted) return;
            const monotonicDeadline = readMonotonicDeadline(attempt);
            if (monotonicDeadline === null) return;
            setSettled((current) =>
              current?.request === request && current.result.kind === "ready"
                ? {
                    request,
                    result: {
                      ...current.result,
                      monotonicDeadline,
                      reconnectedAttempt:
                        reconnecting || attempt.status === "SUBMITTED"
                          ? attempt
                          : current.result.reconnectedAttempt,
                    },
                  }
                : current,
            );
          },
          () => {
            /* Keep the current estimate until the next successful sync. */
          },
        )
        .finally(() => {
          if (clockRequest === next) readingReconnect = false;
        });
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
