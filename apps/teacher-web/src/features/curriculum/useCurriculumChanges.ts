import { useEffect, useMemo, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { curriculumApi, type CurriculumChangePage } from "./api";

export type CurriculumHistoryTarget = {
  nodeType: "SUBJECT" | "CONCEPT";
  id: string;
  name: string;
};

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useCurriculumChanges(
  session: LoginSession,
  tenantId: string,
  target: CurriculumHistoryTarget,
  enabled: boolean,
) {
  const api = useMemo(() => curriculumApi(baseUrl, session, tenantId), [session, tenantId]);
  const { nodeType, id } = target;
  const scope = `${tenantId}:${session.user.id}:${nodeType}:${id}`;
  const [selection, setSelection] = useState({ scope, page: 0 });
  const page = selection.scope === scope ? selection.page : 0;
  const [attempt, setAttempt] = useState(0);
  // Bind results to the complete request so a render never exposes an earlier tenant or page.
  const query = useMemo(
    () => ({ api, nodeType, id, page, attempt, enabled }),
    [api, nodeType, id, page, attempt, enabled],
  );
  const [result, setResult] = useState<{
    query: typeof query;
    data?: CurriculumChangePage;
    error?: unknown;
  } | null>(null);

  useEffect(() => {
    if (!query.enabled) return;
    const controller = new AbortController();
    let active = true;
    const read =
      query.nodeType === "SUBJECT" ? query.api.listSubjectChanges : query.api.listConceptChanges;
    void read(query.id, query.page, 20, controller.signal)
      .then((data) => {
        if (active) setResult({ query, data });
      })
      .catch((error: unknown) => {
        if (active) setResult({ query, error });
      });
    return () => {
      active = false;
      controller.abort();
    };
  }, [query]);

  const current = enabled && result?.query === query ? result : null;
  const loading = enabled && !current;
  const error = current && "error" in current ? current.error : undefined;
  const status = error instanceof ApiError ? error.status : 0;
  const message =
    !current || !("error" in current)
      ? ""
      : status === 401
        ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
        : status === 403
          ? "Bạn không có quyền xem lịch sử thay đổi."
          : error instanceof Error
            ? error.message
            : "Không thể tải lịch sử thay đổi. Vui lòng thử lại.";

  return {
    data: current?.data ?? null,
    loading,
    error: message,
    canRetry: status !== 401 && status !== 403,
    page,
    previous() {
      if (!loading && page > 0) setSelection({ scope, page: page - 1 });
    },
    next() {
      if (!loading && current?.data?.hasNext) setSelection({ scope, page: page + 1 });
    },
    retry() {
      setAttempt((value) => value + 1);
    },
  };
}
