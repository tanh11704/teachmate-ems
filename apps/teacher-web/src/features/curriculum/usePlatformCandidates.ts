import { useEffect, useMemo, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { curriculumApi, type PlatformSubject } from "./api";
import { sortSubjectsByGradeAndName, toCandidateErrorState } from "./useSubjectCandidates";

export type PlatformCandidateSubject = Omit<PlatformSubject, "gradeLevel"> & { gradeLevel: string };

export type PlatformCandidateConcept = {
  id: string;
  name: string;
  lessonId: string;
  status: "ACTIVE";
};

export type PlatformCandidateLesson = {
  id: string;
  name: string;
  concepts: PlatformCandidateConcept[];
};

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

/**
 * Loads published platform subjects and a subject's lesson tree for prerequisite selection.
 */
export function usePlatformCandidates(
  session: LoginSession,
  tenantId: string,
  loadSubjects: boolean,
  treeSubjectId: string | null,
) {
  const api = useMemo(() => curriculumApi(baseUrl, session, tenantId), [session, tenantId]);
  const [subjectsAttempt, setSubjectsAttempt] = useState(0);
  const [treeAttempt, setTreeAttempt] = useState(0);

  const subjectsQuery = useMemo(() => ({ api, attempt: subjectsAttempt }), [api, subjectsAttempt]);
  const [subjectsResult, setSubjectsResult] = useState<{
    query: typeof subjectsQuery;
    items?: PlatformCandidateSubject[];
    error?: unknown;
  } | null>(null);

  useEffect(() => {
    if (!loadSubjects) return;
    let active = true;
    const controller = new AbortController();
    void subjectsQuery.api.listPlatformSubjects(controller.signal).then(
      (items) => {
        if (!active) return;
        const sorted = sortSubjectsByGradeAndName(
          items.map((item) => ({ ...item, gradeLevel: item.gradeLevel ?? "" })),
        );
        setSubjectsResult({ query: subjectsQuery, items: sorted });
      },
      (error: unknown) => {
        if (active) setSubjectsResult({ query: subjectsQuery, error });
      },
    );
    return () => {
      active = false;
      controller.abort();
    };
  }, [loadSubjects, subjectsQuery]);

  const treeQuery = useMemo(
    () => ({ api, subjectId: treeSubjectId, attempt: treeAttempt }),
    [api, treeSubjectId, treeAttempt],
  );
  const [treeResult, setTreeResult] = useState<{
    query: typeof treeQuery;
    lessons?: PlatformCandidateLesson[];
    error?: unknown;
  } | null>(null);

  useEffect(() => {
    const subjectId = treeQuery.subjectId;
    if (!subjectId) return;
    let active = true;
    const controller = new AbortController();
    void treeQuery.api.getPlatformTree(subjectId, controller.signal).then(
      (tree) => {
        if (!active) return;
        const lessons: PlatformCandidateLesson[] = tree.chapters.flatMap((chapter) =>
          chapter.lessons.map((lesson) => ({
            id: lesson.id,
            name: lesson.name,
            concepts: lesson.concepts.map((concept) => ({
              id: concept.id,
              name: concept.name,
              lessonId: lesson.id,
              status: "ACTIVE" as const,
            })),
          })),
        );
        setTreeResult({ query: treeQuery, lessons });
      },
      (error: unknown) => {
        if (!active) return;
        if (error instanceof ApiError && error.status === 404) {
          // 404 means this subject is no longer in the latest published release; show empty state.
          setTreeResult({ query: treeQuery, lessons: [] });
          return;
        }
        setTreeResult({ query: treeQuery, error });
      },
    );
    return () => {
      active = false;
      controller.abort();
    };
  }, [treeQuery]);

  const currentSubjects = subjectsResult?.query === subjectsQuery ? subjectsResult : null;
  const subjectsProblem =
    currentSubjects && "error" in currentSubjects
      ? toCandidateErrorState(
          currentSubjects.error,
          "Không thể tải danh sách môn học. Vui lòng thử lại.",
        )
      : null;

  const currentTree = treeResult?.query === treeQuery ? treeResult : null;
  const lessonsProblem =
    currentTree && "error" in currentTree
      ? toCandidateErrorState(
          currentTree.error,
          "Không thể tải danh sách kiến thức. Vui lòng thử lại.",
        )
      : null;

  return {
    subjects: currentSubjects?.items ?? [],
    loadingSubjects: loadSubjects && !currentSubjects,
    subjectsError: subjectsProblem?.message ?? "",
    canRetrySubjects: subjectsProblem?.canRetry ?? false,
    retrySubjects: () => setSubjectsAttempt((value) => value + 1),
    lessons: currentTree?.lessons ?? [],
    loadingLessons: Boolean(treeSubjectId) && !currentTree,
    lessonsError: lessonsProblem?.message ?? "",
    canRetryLessons: lessonsProblem?.canRetry ?? false,
    retryLessons: () => setTreeAttempt((value) => value + 1),
  };
}
