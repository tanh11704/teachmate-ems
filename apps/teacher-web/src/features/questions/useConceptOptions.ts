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
  const scope = useMemo(() => ({ api, source, attempt }), [api, source, attempt]);
  const [list, setList] = useState<{
    scope: typeof scope;
    subjects: OptionsData["subjects"];
    error?: unknown;
  }>();
  const currentList = list?.scope === scope ? list : undefined;
  const subjects = currentList?.subjects ?? emptyData.subjects;
  const selectedSubjectId =
    (subjects.find((item) => item.id === subjectId) ?? subjects[0])?.id ?? null;
  const query = useMemo(() => ({ scope, selectedSubjectId }), [scope, selectedSubjectId]);
  const [result, setResult] = useState<{
    query: typeof query;
    options: ConceptOption[];
    error?: { message: string; canRetry: boolean };
  }>();

  useEffect(() => {
    let active = true;
    const controller = new AbortController();
    const read =
      scope.source === "WORKSPACE"
        ? scope.api
            .listSubjects({ status: "ACTIVE" })
            .then((items) => items.filter((item) => item.status === "ACTIVE"))
        : scope.api.listPlatformSubjects(controller.signal);
    void read
      .then((items) => {
        if (active) setList({ scope, subjects: items.map(({ id, name }) => ({ id, name })) });
      })
      .catch((error: unknown) => {
        if (active) setList({ scope, subjects: [], error });
      });
    return () => {
      active = false;
      controller.abort();
    };
  }, [scope]);

  useEffect(() => {
    const selectedId = query.selectedSubjectId;
    if (!selectedId) return;
    let active = true;
    const controller = new AbortController();
    async function load() {
      try {
        const tree =
          query.scope.source === "WORKSPACE"
            ? await query.scope.api.getTree(selectedId)
            : await query.scope.api.getPlatformTree(selectedId, controller.signal);
        if (!active) return;
        const options = tree.chapters.flatMap((chapter) =>
          chapter.lessons.flatMap((lesson) =>
            lesson.concepts
              .filter((concept) => !("status" in concept) || concept.status === "ACTIVE")
              .map((concept) => ({
                conceptId: concept.id,
                name: concept.name,
                subjectName: tree.subject.name,
                chapterName: chapter.name,
                lessonName: lesson.name,
                source: query.scope.source,
              })),
          ),
        );
        setResult({ query, options });
      } catch (reason: unknown) {
        if (!active) return;
        setResult({
          query,
          options: [],
          error: problemOf(reason),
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
  const loading = !currentList || (selectedSubjectId !== null && !current);
  const error =
    currentList && "error" in currentList ? problemOf(currentList.error) : (current?.error ?? null);
  const options = current?.options ?? emptyData.options;
  return {
    subjects,
    selectedSubjectId,
    options,
    loading,
    error,
    empty: !loading && !error && options.length === 0,
    retry: () => setAttempt((value) => value + 1),
  };
}

function problemOf(reason: unknown) {
  const status = reason instanceof ApiError ? reason.status : 0;
  const message =
    status === 401
      ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
      : status === 403
        ? "Bạn chưa có quyền xem chương trình trong không gian làm việc này."
        : status === 404
          ? "Môn này vừa được cập nhật. Bấm “Thử lại” để tải bản mới nhất."
          : "Không tải được chương trình. Vui lòng thử lại.";
  return { message, canRetry: status !== 401 && status !== 403 };
}
