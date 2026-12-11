import { useEffect, useEffectEvent, useMemo, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { examSessionApi, type StudentAttempt } from "./api";

type AttemptResult =
  { kind: "ready"; attempt: StudentAttempt } | { kind: "notFound" | "denied" | "error" };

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
    void load(request.attemptId, signal).then(
      (attempt) => {
        if (!signal.aborted) setSettled({ request, result: { kind: "ready", attempt } });
      },
      (error: unknown) => {
        if (signal.aborted) return;
        const status = error instanceof ApiError ? error.status : null;
        const kind = status === 404 ? "notFound" : status === 403 ? "denied" : "error";
        setSettled({ request, result: { kind } });
      },
    );
    return () => controller.abort();
  }, [request]);

  return {
    api,
    result: settled?.request === request ? settled.result : { kind: "loading" as const },
    retry: () => setRevision((current) => current + 1),
  };
}
