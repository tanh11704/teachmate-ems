import { useEffect, useMemo, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { canReadItemAnalysis } from "./access";
import { assessmentApi } from "./api";
import type { ItemAnalysisReport } from "./itemAnalysis";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
type Outcome =
  { status: "ready"; report: ItemAnalysisReport } | { status: "forbidden" | "missing" | "error" };
type State = Outcome | { status: "loading" | "retrying" };

export function useItemAnalysis(assessmentId: string, publicationId: string) {
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  const api = useMemo(
    () =>
      session && workspaceId && canReadItemAnalysis(session, workspaceId)
        ? assessmentApi(baseUrl, session, workspaceId)
        : null,
    [session, workspaceId],
  );
  const [revision, setRevision] = useState(0);
  const scope = useMemo(
    () => ({ api, assessmentId, publicationId }),
    [api, assessmentId, publicationId],
  );
  const request = useMemo(() => ({ scope, revision }), [scope, revision]);
  const [result, setResult] = useState<{ request: typeof request; outcome: Outcome }>();
  useEffect(() => {
    const { api, assessmentId, publicationId } = request.scope;
    if (!api) return;
    let current = true;
    void api
      .itemAnalysis(assessmentId, publicationId)
      .then((report) => {
        if (current) setResult({ request, outcome: { status: "ready", report } });
      })
      .catch((error: unknown) => {
        if (!current) return;
        const status =
          error instanceof ApiError && error.status === 403
            ? "forbidden"
            : error instanceof ApiError && error.status === 404
              ? "missing"
              : "error";
        setResult({ request, outcome: { status } });
      });
    return () => {
      current = false;
    };
  }, [request]);

  const state: State = !workspaceId
    ? { status: "missing" }
    : !api
      ? { status: "forbidden" }
      : result?.request === request
        ? result.outcome
        : result?.request.scope === scope && result.outcome.status === "error"
          ? { status: "retrying" }
          : { status: "loading" };
  return { state, session, workspaceId, retry: () => setRevision((value) => value + 1) };
}
