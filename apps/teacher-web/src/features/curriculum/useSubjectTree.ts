import { useEffect, useMemo, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError, type ApiFieldError } from "@teachmate/api-client";
import { curriculumApi, type SubjectTree } from "./api";
import { messageOf } from "./useSubjects";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useSubjectTree(session: LoginSession, tenantId: string, subjectId: string) {
  const api = useMemo(() => curriculumApi(baseUrl, session, tenantId), [session, tenantId]);
  const [tree, setTree] = useState<SubjectTree | null>(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<ApiFieldError[]>([]);
  const [reloadCount, setReloadCount] = useState(0);

  useEffect(() => {
    let active = true;
    setLoading(true);
    void api
      .getTree(subjectId)
      .then((item) => {
        if (active) setTree(item);
      })
      .catch((reason: unknown) => {
        if (active) setError(messageOf(reason));
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [api, subjectId, reloadCount]);

  async function run(action: () => Promise<unknown>, onError?: (reason: unknown) => void) {
    setBusy(true);
    setError("");
    setFieldErrors([]);
    try {
      await action();
      // The server owns sibling order, so the tree is reloaded instead of patched locally.
      setReloadCount((count) => count + 1);
      return true;
    } catch (reason) {
      setError(messageOf(reason));
      if (reason instanceof ApiError) setFieldErrors(reason.fieldErrors);
      onError?.(reason);
      return false;
    } finally {
      setBusy(false);
    }
  }

  return {
    tree,
    loading,
    busy,
    error,
    fieldErrors,
    addTopic: (parentId: string | null, name: string) =>
      run(() => api.createTopic(subjectId, { parentId, name })),
    updateTopic: (id: string, input: { name: string; parentId?: string }) =>
      run(() => api.updateTopic(id, input)),
    reorderTopics: (parentId: string | null, topicIds: string[]) =>
      run(() => api.reorderTopics(subjectId, parentId, topicIds)),
    deleteTopic: (id: string) => run(() => api.deleteTopic(id)),
    addConcept: (lessonId: string, name: string) =>
      run(() => api.createConcept(lessonId, { name })),
    updateConcept: (id: string, input: { name: string; description: string; lessonId: string }) =>
      run(() => api.updateConcept(id, input)),
    reorderConcepts: (lessonId: string, conceptIds: string[]) =>
      run(() => api.reorderConcepts(lessonId, conceptIds)),
    deleteConcept: (id: string, onInUse?: () => void) =>
      run(
        () => api.deleteConcept(id),
        (reason) => {
          if (reason instanceof ApiError && reason.code === "CURRICULUM_CONCEPT_IN_USE")
            onInUse?.();
        },
      ),
    archiveConcept: (id: string) => run(() => api.archiveConcept(id)),
    restoreConcept: (id: string) => run(() => api.restoreConcept(id)),
    clearErrors() {
      setError("");
      setFieldErrors([]);
    },
  };
}

export type SubjectTreeState = ReturnType<typeof useSubjectTree>;
