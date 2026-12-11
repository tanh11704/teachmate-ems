import { useEffect, useMemo, useState } from "react";
import type { LoginSession } from "@teachmate/auth";
import { ApiError, type ApiFieldError } from "@teachmate/api-client";
import { curriculumApi, type SaveSubjectInput, type Subject, type SubjectFilter } from "./api";

const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

export function useSubjects(session: LoginSession, tenantId: string, filter: SubjectFilter) {
  const api = useMemo(() => curriculumApi(baseUrl, session, tenantId), [session, tenantId]);
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<ApiFieldError[]>([]);
  const [reloadCount, setReloadCount] = useState(0);
  const { q, gradeLevel, status } = filter;

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError("");
    void api
      .listSubjects({ q, gradeLevel, status })
      .then((items) => {
        if (active) setSubjects(items);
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
  }, [api, q, gradeLevel, status, reloadCount]);

  async function run(action: () => Promise<unknown>, restoring = false) {
    setBusy(true);
    setError("");
    setFieldErrors([]);
    try {
      await action();
      // Reloading keeps the list in server order and honours the active filter.
      setReloadCount((count) => count + 1);
      return true;
    } catch (reason) {
      setError(
        restoring && reason instanceof ApiError && reason.code === "CURRICULUM_NAME_DUPLICATE"
          ? "Không thể khôi phục vì đã có môn đang dùng trùng tên, khối lớp và bộ chương trình. Hãy đổi thông tin môn đang dùng rồi thử lại."
          : messageOf(reason),
      );
      if (reason instanceof ApiError) setFieldErrors(reason.fieldErrors);
      return false;
    } finally {
      setBusy(false);
    }
  }

  return {
    subjects,
    loading,
    busy,
    error,
    fieldErrors,
    create: (input: SaveSubjectInput) => run(() => api.createSubject(input)),
    update: (id: string, input: SaveSubjectInput) => run(() => api.updateSubject(id, input)),
    restore: (id: string) => run(() => api.restoreSubject(id), true),
    archive: (id: string) => run(() => api.archiveSubject(id)),
    clearErrors() {
      setError("");
      setFieldErrors([]);
    },
  };
}

export function messageOf(reason: unknown) {
  return reason instanceof Error
    ? reason.message
    : "Không thể cập nhật chương trình học. Vui lòng thử lại.";
}
