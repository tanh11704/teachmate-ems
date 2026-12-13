import { useEffect, useMemo, useRef, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { curriculumApi, type ConceptPrerequisites, type PrerequisiteSource } from "./api";

export function useConceptPrerequisites(
  session: LoginSession,
  tenantId: string,
  id: string,
  enabled: boolean,
) {
  const api = useMemo(
    () =>
      curriculumApi(
        import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
        session,
        tenantId,
      ),
    [session, tenantId],
  );
  const [attempt, setAttempt] = useState(0);
  const query = useMemo(() => ({ api, id, attempt }), [api, id, attempt]);
  const [result, setResult] = useState<{
    query: typeof query;
    data?: ConceptPrerequisites;
    error?: unknown;
  } | null>(null);
  const [mutation, setMutation] = useState<{ query: typeof query; error?: unknown } | null>(null);
  const active = useRef<object | null>(null);
  useEffect(() => {
    if (!enabled) return;
    active.current = query;
    const controller = new AbortController();
    void query.api.getPrerequisites(query.id, controller.signal).then(
      (data) => {
        if (active.current === query) setResult({ query, data });
      },
      (error) => {
        if (active.current === query) setResult({ query, error });
      },
    );
    return () => {
      active.current = null;
      controller.abort();
    };
  }, [query, enabled]);
  const current = result?.query === query ? result : null;
  const busy = mutation?.query === query && !("error" in mutation);
  const error = mutation?.query === query && "error" in mutation ? mutation.error : current?.error;
  const status = error instanceof ApiError ? error.status : 0;
  const message = !error
    ? ""
    : status === 401
      ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
      : status === 403
        ? "Bạn không có quyền thực hiện thao tác này."
        : error instanceof Error
          ? error.message
          : "Không thể tải tiên quyết. Vui lòng thử lại.";
  const pending = useRef(false);
  async function mutate(prerequisiteId: string, remove: boolean, source?: PrerequisiteSource) {
    if (!enabled || pending.current) return false;
    pending.current = true;
    setMutation({ query });
    try {
      await (remove
        ? api.removePrerequisite(id, prerequisiteId)
        : source
          ? api.addPrerequisite(id, prerequisiteId, source)
          : api.addPrerequisite(id, prerequisiteId));
      if (active.current !== query) return false;
      setMutation(null);
      setAttempt((value) => value + 1);
      return true;
    } catch (error: unknown) {
      if (active.current === query) setMutation({ query, error });
      return false;
    } finally {
      pending.current = false;
    }
  }
  return {
    data: current?.data,
    loading: !current,
    busy,
    error: message,
    canRetry: status !== 401 && status !== 403,
    retry: () => setAttempt((value) => value + 1),
    add: (value: string, source?: PrerequisiteSource) => mutate(value, false, source),
    remove: (value: string) => mutate(value, true),
  };
}
