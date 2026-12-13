import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { useEffect, useEffectEvent, useMemo, useState } from "react";
import { resultsApi, type StudentAttemptResult } from "./api";

type ResultState =
  | { kind: "ready"; result: StudentAttemptResult }
  | { kind: "forbidden" | "notFound" | "notSubmitted" | "error" };

export function useAttemptResult(session: LoginSession, tenantId: string, attemptId: string) {
  const [revision, setRevision] = useState(0);
  const request = useMemo(
    () => ({ accountId: session.user.id, tenantId, attemptId, revision }),
    [session.user.id, tenantId, attemptId, revision],
  );
  const [settled, setSettled] = useState<{ request: typeof request; state: ResultState }>();
  const load = useEffectEvent((id: string, signal: AbortSignal) =>
    resultsApi(session, tenantId).get(id, signal),
  );

  useEffect(() => {
    const controller = new AbortController();
    const finish = (state: ResultState) => {
      if (!controller.signal.aborted) setSettled({ request, state });
    };
    void load(
      request.attemptId,
      AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)]),
    ).then(
      (result) => finish({ kind: "ready", result }),
      (error: unknown) => {
        if (error instanceof ApiError) {
          if (error.status === 403) return finish({ kind: "forbidden" });
          if (error.status === 404) return finish({ kind: "notFound" });
          if (error.status === 409 && error.code === "ATTEMPT_NOT_SUBMITTED")
            return finish({ kind: "notSubmitted" });
        }
        finish({ kind: "error" });
      },
    );
    return () => controller.abort();
  }, [request]);

  return {
    state: settled?.request === request ? settled.state : { kind: "loading" as const },
    retry: () => setRevision((current) => current + 1),
  };
}
