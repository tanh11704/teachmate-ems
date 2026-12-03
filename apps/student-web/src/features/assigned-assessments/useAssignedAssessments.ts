import { useEffect, useMemo, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { assignedAssessmentApi, type AssignmentFilter, type StudentAssignmentPage } from "./api";

type Query = { filter: AssignmentFilter; page: number };
type ListResult =
  { kind: "ready"; data: StudentAssignmentPage } | { kind: "denied" } | { kind: "error" };

export function useAssignedAssessments(session: LoginSession, tenantId: string) {
  const api = useMemo(() => assignedAssessmentApi(session, tenantId), [session, tenantId]);
  const [query, setQuery] = useState<Query>({ filter: "OPEN", page: 0 });
  const [revision, setRevision] = useState(0);
  const request = useMemo(() => ({ api, query, revision }), [api, query, revision]);
  const [settled, setSettled] = useState<{ request: typeof request; result: ListResult } | null>(
    null,
  );

  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    void request.api
      .list(request.query.filter, request.query.page, signal)
      .then((data) => {
        if (signal.aborted) return;
        const lastPage = Math.max(data.totalPages - 1, 0);
        if (request.query.page > lastPage) {
          setQuery((current) =>
            current === request.query ? { ...current, page: lastPage } : current,
          );
          return;
        }
        setSettled({ request, result: { kind: "ready", data } });
      })
      .catch((error: unknown) => {
        if (signal.aborted) return;
        setSettled({
          request,
          result: { kind: error instanceof ApiError && error.status === 403 ? "denied" : "error" },
        });
      });
    return () => controller.abort();
  }, [request]);

  const result = settled?.request === request ? settled.result : { kind: "loading" as const };
  const pagination =
    settled?.result.kind === "ready" &&
    settled.request.api === api &&
    settled.request.query.filter === query.filter
      ? settled.result.data
      : null;
  return {
    ...query,
    result,
    pagination,
    selectFilter: (filter: AssignmentFilter) =>
      setQuery((current) => (current.filter === filter ? current : { filter, page: 0 })),
    selectPage: (page: number) => {
      if (result.kind === "ready") setQuery((current) => ({ ...current, page }));
    },
    refresh: () => setRevision((value) => value + 1),
  };
}
