import { useEffect, useMemo, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { assignmentApi, type AssignmentDiagnosticScope } from "./api";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

type ScopeResult =
  | { status: "ready"; scope: AssignmentDiagnosticScope }
  | { status: "forbidden" }
  | { status: "error"; message: string };
type ScopeState = ScopeResult | { status: "idle" | "loading" };

export function useDiagnosticScope(assessmentId: string, assignmentId: string, expanded: boolean) {
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  const [revision, setRevision] = useState(0);
  const request = useMemo(
    () =>
      expanded && session && workspaceId
        ? { session, workspaceId, assessmentId, assignmentId, revision }
        : null,
    [expanded, session, workspaceId, assessmentId, assignmentId, revision],
  );
  const [result, setResult] = useState<{ request: typeof request; state: ScopeResult } | null>(
    null,
  );

  useEffect(() => {
    if (!request) return;
    const controller = new AbortController();
    const api = assignmentApi(baseUrl, request.session, request.workspaceId);
    const finish = (state: ScopeResult) => {
      if (!controller.signal.aborted) setResult({ request, state });
    };
    void api
      .diagnosticScope(request.assessmentId, request.assignmentId, controller.signal)
      .then((scope) => finish({ status: "ready", scope }))
      .catch((error: unknown) => finish(scopeError(error)));
    return () => controller.abort();
  }, [request]);

  // Match the result to the current request before rendering to avoid showing another workspace's
  // data while React runs effect cleanup.
  let state: ScopeState = { status: "idle" };
  if (expanded) {
    if (!request) state = { status: "forbidden" };
    else state = result?.request === request ? result.state : { status: "loading" };
  }
  return { state, reload: () => setRevision((current) => current + 1) };
}

function scopeError(reason: unknown): ScopeResult {
  if (reason instanceof ApiError) {
    if (reason.status === 403) return { status: "forbidden" };
    if (reason.status === 404)
      return { status: "error", message: "Không tìm thấy phạm vi kiểm tra của lần giao bài này." };
  }
  return {
    status: "error",
    message:
      reason instanceof Error && reason.message
        ? reason.message
        : "Không tải được phạm vi kiểm tra.",
  };
}
