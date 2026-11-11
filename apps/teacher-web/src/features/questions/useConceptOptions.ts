import { useEffect, useMemo, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { curriculumApi } from "../curriculum/api";

export type ConceptSource = "WORKSPACE" | "PLATFORM";
export type ConceptOption = {
  conceptId: string;
  name: string;
  subjectName: string;
  chapterName: string;
  lessonName: string;
  source: ConceptSource;
};
type OptionsData = {
  subjects: { id: string; name: string }[];
  selectedSubjectId: string | null;
  options: ConceptOption[];
};
const emptyData: OptionsData = { subjects: [], selectedSubjectId: null, options: [] };
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useConceptOptions(
  session: LoginSession,
  tenantId: string,
  source: ConceptSource,
  subjectId = "",
) {
  const api = useMemo(() => curriculumApi(baseUrl, session, tenantId), [session, tenantId]);
  const [attempt, setAttempt] = useState(0);
  const query = useMemo(
    () => ({ api, source, subjectId, attempt }),
    [api, source, subjectId, attempt],
  );
  const [result, setResult] = useState<{
    query: typeof query;
    data: OptionsData;
    loading: boolean;
    error?: { message: string; canRetry: boolean };
  }>();

  useEffect(() => {
    let active = true;
    const controller = new AbortController();
    let data = emptyData;
    async function load() {
      try {
        const subjects =
          query.source === "WORKSPACE"
            ? (await query.api.listSubjects({ status: "ACTIVE" })).filter(
                (item) => item.status === "ACTIVE",
              )
            : await query.api.listPlatformSubjects(controller.signal);
        if (!active) return;
        const selected = subjects.find((item) => item.id === query.subjectId) ?? subjects[0];
        data = {
          subjects: subjects.map(({ id, name }) => ({ id, name })),
          selectedSubjectId: selected?.id ?? null,
          options: [],
        };
        setResult({ query, data, loading: Boolean(selected) });
        if (!selected) return;
        const tree =
          query.source === "WORKSPACE"
            ? await query.api.getTree(selected.id)
            : await query.api.getPlatformTree(selected.id, controller.signal);
        if (!active) return;
        data = {
          ...data,
          options: tree.chapters.flatMap((chapter) =>
            chapter.lessons.flatMap((lesson) =>
              lesson.concepts
                .filter((concept) => !("status" in concept) || concept.status === "ACTIVE")
                .map((concept) => ({
                  conceptId: concept.id,
                  name: concept.name,
                  subjectName: tree.subject.name,
                  chapterName: chapter.name,
                  lessonName: lesson.name,
                  source: query.source,
                })),
            ),
          ),
        };
        setResult({ query, data, loading: false });
      } catch (reason: unknown) {
        if (!active) return;
        const status = reason instanceof ApiError ? reason.status : 0;
        const message =
          status === 401
            ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
            : status === 403
              ? "Bạn chưa có quyền xem chương trình trong không gian làm việc này."
              : status === 404
                ? "Môn này vừa được cập nhật. Bấm “Thử lại” để tải bản mới nhất."
                : "Không tải được chương trình. Vui lòng thử lại.";
        setResult({
          query,
          data,
          loading: false,
          error: { message, canRetry: status !== 401 && status !== 403 },
        });
      }
    }
    void load();
    return () => {
      active = false;
      controller.abort();
    };
  }, [query]);

  // Bind data to the full request identity, including session, before effects run.
  const current = result?.query === query ? result : undefined;
  const loading = current?.loading ?? true;
  const error = current?.error ?? null;
  const data = current?.data ?? emptyData;
  return {
    ...data,
    loading,
    error,
    empty: !loading && !error && data.options.length === 0,
    retry: () => setAttempt((value) => value + 1),
  };
}
