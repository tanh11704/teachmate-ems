import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { useCallback, useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import {
  confirmImportConceptSuggestions,
  generateImportConceptSuggestions,
  getImportConceptSuggestions,
  getQuestionImport,
  reviewImportCandidateConcepts,
  type ConceptSuggestionConfirmation,
  type ConceptSuggestionQueue,
  type QuestionImport,
} from "./api";
import type { ConceptSource } from "./useConceptOptions";

type Action = "generate" | "confirm" | `review:${number}`;
type Problem = { message: string; canRetry: boolean };
type QueueState = {
  queue: ConceptSuggestionQueue | null;
  results: ConceptSuggestionConfirmation[];
  error: Problem | null;
  pending: Action | null;
  loading: boolean;
};
const initialState: QueueState = {
  queue: null,
  results: [],
  error: null,
  pending: null,
  loading: true,
};

function problemOf(reason: unknown): Problem {
  const status = reason instanceof ApiError ? reason.status : 0;
  return {
    message:
      status === 401
        ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
        : status === 403
          ? "Bạn chưa có quyền duyệt khái niệm trong không gian làm việc này."
          : status === 409
            ? "Bản nhập đã thay đổi, hãy tải lại."
            : status === 422 && reason instanceof ApiError
              ? reason.message
              : "Không thể tải hoặc lưu gợi ý khái niệm. Vui lòng thử lại.",
    canRetry: status !== 401 && status !== 403,
  };
}

export function useConceptSuggestions(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  importId: string | null,
  onImportChange: (batch: QuestionImport) => void,
) {
  const scope = useMemo(
    () => ({ baseUrl, session, workspaceId, importId }),
    [baseUrl, session, workspaceId, importId],
  );
  const [snapshot, setSnapshot] = useState<{ scope: typeof scope; data: QueueState }>();
  const current = snapshot?.scope === scope ? snapshot.data : initialState;
  const active = useRef<{ scope: typeof scope; busy: boolean; refreshImport: boolean } | null>(
    null,
  );

  useLayoutEffect(() => {
    const request = { scope, busy: false, refreshImport: false };
    active.current = request;
    return () => {
      active.current = null;
    };
  }, [scope]);

  const execute = useCallback(
    async (
      pending: Action | null,
      load: (
        id: string,
      ) => Promise<{ queue: ConceptSuggestionQueue; results?: ConceptSuggestionConfirmation[] }>,
      changesMapping = false,
    ) => {
      const request = active.current;
      const id = scope.importId;
      if (!id || !request || request.scope !== scope || request.busy) return false;
      request.busy = true;
      const update = (patch: Partial<QueueState>) => {
        if (active.current !== request) return;
        setSnapshot((previous) => ({
          scope,
          data: { ...(previous?.scope === scope ? previous.data : initialState), ...patch },
        }));
      };
      update({ pending, loading: pending === null, error: null });
      let response: Awaited<ReturnType<typeof load>> | undefined;
      const refreshBatch = async () => {
        const batch = await getQuestionImport(scope.baseUrl, scope.session, scope.workspaceId, id);
        if (active.current === request) {
          onImportChange(batch);
          request.refreshImport = false;
        }
      };
      try {
        if (pending === null && request.refreshImport) await refreshBatch();
        if (active.current !== request) return false;
        response = await load(id);
        if (active.current !== request) return false;
        request.refreshImport ||= changesMapping;
        if (request.refreshImport) await refreshBatch();
        update(response);
      } catch (reason) {
        if (response) update(response);
        if (reason instanceof ApiError && reason.status === 409) request.refreshImport = true;
        const problem = problemOf(reason);
        update({
          error:
            response && changesMapping
              ? { ...problem, message: `Đã lưu lựa chọn. ${problem.message}` }
              : problem,
        });
      } finally {
        request.busy = false;
        update({ pending: null, loading: false });
      }
      return Boolean(response) && active.current === request;
    },
    [scope, onImportChange],
  );

  const reload = useCallback(
    () =>
      execute(null, async (id) => ({
        queue: await getImportConceptSuggestions(
          scope.baseUrl,
          scope.session,
          scope.workspaceId,
          id,
        ),
      })),
    [execute, scope],
  );

  useEffect(() => {
    void reload();
  }, [reload]);

  return {
    ...current,
    loading: scope.importId !== null && current.loading,
    reload,
    generate: (subjectId: string, source: ConceptSource) =>
      execute("generate", async (id) => ({
        queue: await generateImportConceptSuggestions(baseUrl, session, workspaceId, id, {
          subjectId,
          source,
        }),
        results: [],
      })),
    confirm: (ids: string[]) =>
      execute(
        "confirm",
        (id) => confirmImportConceptSuggestions(baseUrl, session, workspaceId, id, ids),
        true,
      ),
    review: (index: number, conceptIds: string[], primaryConceptId: string | null) =>
      execute(
        `review:${index}`,
        async (id) => ({
          queue: await reviewImportCandidateConcepts(baseUrl, session, workspaceId, id, index, {
            conceptIds,
            primaryConceptId,
          }),
        }),
        true,
      ),
  };
}
