import { useEffect, useMemo, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { curriculumApi, type CurriculumApi } from "./api";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

const readSubjects = (api: CurriculumApi, _id: string, signal: AbortSignal) =>
  api.listPlatformSubjects(signal);
const readTree = (api: CurriculumApi, id: string, signal: AbortSignal) =>
  api.getPlatformTree(id, signal);

/** Reads the published platform curriculum; teachers never see the admins' draft. */
export function usePlatformCurriculum(session: LoginSession, tenantId: string, chosenId: string) {
  const api = useMemo(() => curriculumApi(baseUrl, session, tenantId), [session, tenantId]);
  const [attempt, setAttempt] = useState(0);
  const subjects = useBoundRead(api, "", attempt, readSubjects);
  // Fall back to the first subject so the outline is visible without an extra click.
  const selected =
    subjects.data?.find((subject) => subject.id === chosenId) ?? subjects.data?.[0] ?? null;
  const tree = useBoundRead(api, selected?.id, attempt, readTree);
  return {
    subjects: subjects.data ?? [],
    selected,
    tree: tree.data,
    loadingSubjects: subjects.loading,
    loadingTree: tree.loading,
    listProblem: problemOf(subjects.error),
    treeProblem: problemOf(tree.error),
    // A missing subject means a newer version was published, so the list is reloaded too.
    retry: () => setAttempt((value) => value + 1),
  };
}

export type PlatformProblem = { message: string; canRetry: boolean };

/** Binds each result to the request that produced it, so a late response never leaks across. */
function useBoundRead<T>(
  api: CurriculumApi,
  id: string | undefined,
  attempt: number,
  read: (api: CurriculumApi, id: string, signal: AbortSignal) => Promise<T>,
) {
  const query = useMemo(() => ({ api, id, attempt }), [api, id, attempt]);
  const [result, setResult] = useState<{ query: typeof query; data?: T; error?: unknown }>();

  useEffect(() => {
    if (query.id === undefined) return;
    const controller = new AbortController();
    let active = true;
    void read(query.api, query.id, controller.signal)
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
  }, [query, read]);

  const current = result?.query === query ? result : undefined;
  return {
    data: current?.data ?? null,
    error: current && "error" in current ? current.error : undefined,
    loading: query.id !== undefined && !current,
  };
}

const MESSAGES: Record<number, string> = {
  401: "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.",
  403: "Bạn chưa có quyền xem chương trình chuẩn trong không gian làm việc này.",
  404: "Môn này vừa được cập nhật. Bấm “Thử lại” để tải bản mới nhất.",
};

function problemOf(error: unknown): PlatformProblem | null {
  if (error === undefined) return null;
  const status = error instanceof ApiError ? error.status : 0;
  const fallback =
    error instanceof Error && error.message
      ? error.message
      : "Không tải được chương trình chuẩn. Hãy kiểm tra kết nối mạng rồi bấm “Thử lại”.";
  return { message: MESSAGES[status] ?? fallback, canRetry: status !== 401 && status !== 403 };
}
