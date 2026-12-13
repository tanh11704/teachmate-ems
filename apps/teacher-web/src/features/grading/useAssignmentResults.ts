import { ApiError } from "@teachmate/api-client";
import { useEffect, useEffectEvent, useMemo, useRef, useState } from "react";
import type { AssignmentResultsApi } from "./api";

type Settled<T> = { kind: "ready"; data: T } | { kind: "forbidden" | "notFound" | "error" };

export function useResultResource<T>(
  requestKey: string,
  enabled: boolean,
  load: ((signal: AbortSignal) => Promise<T>) | null,
) {
  const [revision, setRevision] = useState(0);
  const request = useMemo(
    () => (enabled ? { requestKey, revision } : null),
    [enabled, requestKey, revision],
  );
  const [settled, setSettled] = useState<{ request: typeof request; result: Settled<T> }>();
  const read = useEffectEvent((signal: AbortSignal) => load?.(signal));
  const canRead = load !== null;

  useEffect(() => {
    if (!request || !canRead) return;
    const controller = new AbortController();
    const finish = (result: Settled<T>) => {
      if (!controller.signal.aborted) setSettled({ request, result });
    };
    void read(AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)]))?.then(
      (data) => finish({ kind: "ready", data }),
      (error: unknown) => {
        const status = error instanceof ApiError ? error.status : null;
        finish({ kind: status === 403 ? "forbidden" : status === 404 ? "notFound" : "error" });
      },
    );
    return () => controller.abort();
  }, [canRead, request]);

  return {
    state: !canRead
      ? { kind: "forbidden" as const }
      : settled?.request === request
        ? settled.result
        : { kind: "loading" as const },
    reload: () => setRevision((current) => current + 1),
    update: (replace: (value: T) => T) =>
      setSettled((previous) =>
        previous?.request === request && previous.result.kind === "ready"
          ? { request, result: { kind: "ready", data: replace(previous.result.data) } }
          : previous,
      ),
  };
}

type ReleaseState = "idle" | "pending" | "success" | "forbidden" | "error";

export function useAssignmentResults(
  api: AssignmentResultsApi | null,
  assessmentId: string,
  assignmentId: string,
  expanded: boolean,
) {
  const list = useResultResource(
    `${assessmentId}:${assignmentId}`,
    expanded,
    api && ((signal) => api.listAssignmentResults(assessmentId, assignmentId, signal)),
  );
  const [releaseState, setReleaseState] = useState<ReleaseState>("idle");
  const pending = useRef<AbortController | null>(null);

  useEffect(() => () => pending.current?.abort(), []);

  async function release() {
    if (
      !api ||
      pending.current ||
      list.state.kind !== "ready" ||
      list.state.data.release.mode !== "MANUAL_RELEASE" ||
      list.state.data.release.releasedAt
    )
      return;
    const controller = new AbortController();
    pending.current = controller;
    setReleaseState("pending");
    try {
      const receipt = await api.releaseAssignmentFeedback(
        assessmentId,
        assignmentId,
        AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)]),
      );
      if (controller.signal.aborted) return;
      list.update((data) => ({ ...data, release: receipt }));
      setReleaseState("success");
    } catch (error) {
      if (!controller.signal.aborted)
        setReleaseState(error instanceof ApiError && error.status === 403 ? "forbidden" : "error");
    } finally {
      if (pending.current === controller) pending.current = null;
    }
  }

  return { state: list.state, reload: list.reload, release, releaseState };
}

export function useAssignmentAttemptResult(
  api: AssignmentResultsApi | null,
  assessmentId: string,
  assignmentId: string,
  attemptId: string,
) {
  return useResultResource(
    `${assessmentId}:${assignmentId}:${attemptId}`,
    true,
    api &&
      ((signal) => api.getAssignmentAttemptResult(assessmentId, assignmentId, attemptId, signal)),
  );
}
