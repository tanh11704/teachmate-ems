import { useEffect, useMemo, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { getQuestionUsageStatistics, type QuestionUsageStatistics } from "./api";

type Result =
  { kind: "ready"; statistics: QuestionUsageStatistics } | { kind: "denied" | "expired" | "error" };

export function useQuestionUsageStatistics(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
  version: number,
) {
  const scope = useMemo(
    () => ({ baseUrl, session, workspaceId, questionId, version }),
    [baseUrl, session, workspaceId, questionId, version],
  );
  const [retryRequest, setRetryRequest] = useState<{ scope: typeof scope }>();
  const activeRetry = retryRequest?.scope === scope ? retryRequest : undefined;
  const request = useMemo(() => ({ ...scope, retry: activeRetry }), [scope, activeRetry]);
  const [settled, setSettled] = useState<{ request: typeof request; result: Result }>();

  useEffect(() => {
    const controller = new AbortController();
    void getQuestionUsageStatistics(
      request.baseUrl,
      request.session,
      request.workspaceId,
      request.questionId,
      request.version,
      controller.signal,
    ).then(
      (statistics) => {
        if (!controller.signal.aborted)
          setSettled({ request, result: { kind: "ready", statistics } });
      },
      (reason: unknown) => {
        if (controller.signal.aborted) return;
        const status = reason instanceof ApiError ? reason.status : null;
        const kind =
          status === 401 ? "expired" : status === 403 || status === 404 ? "denied" : "error";
        setSettled({ request, result: { kind } });
      },
    );
    return () => controller.abort();
  }, [request]);

  const result = settled?.request === request ? settled.result : { kind: "loading" as const };
  return {
    result,
    retrying: activeRetry !== undefined && result.kind === "loading",
    retry: () => setRetryRequest({ scope }),
  };
}
