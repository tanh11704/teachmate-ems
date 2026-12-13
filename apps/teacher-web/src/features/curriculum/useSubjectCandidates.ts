import { useEffect, useMemo, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { curriculumApi, type Concept, type Subject } from "./api";

export type SubjectLesson = { id: string; name: string; concepts: Concept[] };

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

/** Formats a grade level so both "11" and "Lớp 11" render consistently as "Lớp 11". */
export function formatGradeLevel(gradeLevel: string): string {
  const trimmed = gradeLevel.trim();
  if (!trimmed) return "";
  return /^lớp\b/i.test(trimmed) ? trimmed : `Lớp ${trimmed}`;
}

/** Formats "{subjectName} · Lớp {gradeLevel}" for cross-subject badges and picker options. */
export function formatSubjectLabel(name: string, gradeLevel: string): string {
  const formattedGrade = formatGradeLevel(gradeLevel);
  return formattedGrade ? `${name} · ${formattedGrade}` : name;
}

function gradeRank(gradeLevel: string): number {
  const match = gradeLevel.match(/\d+/);
  return match ? Number(match[0]) : Number.POSITIVE_INFINITY;
}

/** Sorts subjects by ascending grade level, then Vietnamese name (case-insensitive). */
export function sortSubjectsByGradeAndName<T extends { gradeLevel: string; name: string }>(
  subjects: T[],
): T[] {
  return [...subjects].sort((a, b) => {
    const rankDiff = gradeRank(a.gradeLevel) - gradeRank(b.gradeLevel);
    if (rankDiff !== 0) return rankDiff;
    const gradeDiff = formatGradeLevel(a.gradeLevel).localeCompare(
      formatGradeLevel(b.gradeLevel),
      "vi",
      {
        numeric: true,
        sensitivity: "base",
      },
    );
    if (gradeDiff !== 0) return gradeDiff;
    return a.name.localeCompare(b.name, "vi", { sensitivity: "base" });
  });
}

export function toCandidateErrorState(error: unknown, fallback: string) {
  const status = error instanceof ApiError ? error.status : 0;
  const message =
    status === 401
      ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
      : status === 403
        ? "Bạn không có quyền xem chương trình trong không gian làm việc này."
        : error instanceof Error && error.message
          ? error.message
          : fallback;
  return { message, canRetry: status !== 401 && status !== 403 };
}

/**
 * Loads ACTIVE subjects (excluding the target's subject) and a subject's lesson tree
 * for cross-subject prerequisite selection or navigation.
 */
export function useSubjectCandidates(
  session: LoginSession,
  tenantId: string,
  excludeSubjectId: string,
  loadSubjects: boolean,
  treeSubjectId: string | null,
) {
  const api = useMemo(() => curriculumApi(baseUrl, session, tenantId), [session, tenantId]);
  const [subjectsAttempt, setSubjectsAttempt] = useState(0);
  const [treeAttempt, setTreeAttempt] = useState(0);

  const subjectsQuery = useMemo(
    () => ({ api, excludeSubjectId, attempt: subjectsAttempt }),
    [api, excludeSubjectId, subjectsAttempt],
  );
  const [subjectsResult, setSubjectsResult] = useState<{
    query: typeof subjectsQuery;
    items?: Subject[];
    error?: unknown;
  } | null>(null);

  useEffect(() => {
    if (!loadSubjects) return;
    let active = true;
    const controller = new AbortController();
    void subjectsQuery.api.listSubjects({ status: "ACTIVE" }, controller.signal).then(
      (items) => {
        if (!active) return;
        const filtered = sortSubjectsByGradeAndName(
          items.filter(
            (item) => item.status === "ACTIVE" && item.id !== subjectsQuery.excludeSubjectId,
          ),
        );
        setSubjectsResult({ query: subjectsQuery, items: filtered });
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
    lessons?: SubjectLesson[];
    error?: unknown;
  } | null>(null);

  useEffect(() => {
    const subjectId = treeQuery.subjectId;
    if (!subjectId) return;
    let active = true;
    const controller = new AbortController();
    void treeQuery.api.getTree(subjectId, controller.signal).then(
      (tree) => {
        if (!active) return;
        const lessons: SubjectLesson[] = tree.chapters.flatMap((chapter) =>
          chapter.lessons.map((lesson) => ({
            id: lesson.id,
            name: lesson.name,
            concepts: lesson.concepts,
          })),
        );
        setTreeResult({ query: treeQuery, lessons });
      },
      (error: unknown) => {
        if (active) setTreeResult({ query: treeQuery, error });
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
