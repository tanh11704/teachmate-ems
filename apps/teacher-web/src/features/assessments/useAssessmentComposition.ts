import { useEffect, useMemo, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { hasPermission } from "@teachmate/auth";
import { useActiveWorkspace, useAuthSession } from "@teachmate/auth/react";
import { assessmentApi, type AssessmentItem, type AssessmentItems } from "./api";
import { assessmentAccess } from "./access";
import { compositionTotals } from "./composition";
import { searchQuestions, type QuestionFilters, type QuestionPage } from "../questions/api";
const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
export function useAssessmentComposition(
  assessmentId: string,
  editable = true,
  onSaved?: () => void,
) {
  const session = useAuthSession()?.session;
  const workspaceId = useActiveWorkspace()?.activeWorkspace?.workspaceId;
  const api = useMemo(
    () => (session && workspaceId ? assessmentApi(baseUrl, session, workspaceId) : null),
    [session, workspaceId],
  );
  const canManage = editable && assessmentAccess(session, workspaceId).canManage;
  const canSearch = Boolean(
    session && workspaceId && hasPermission(session, "CONTENT_READ", workspaceId),
  );
  const [server, setServer] = useState<AssessmentItems | null>(null);
  const [items, setItems] = useState<AssessmentItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [conflict, setConflict] = useState(false);
  const [rowErrors, setRowErrors] = useState<Record<number, string>>({});
  const [reloadKey, setReloadKey] = useState(0);
  const [filters, setFilters] = useState<QuestionFilters>({ page: 0 });
  const [results, setResults] = useState<QuestionPage | null>(null);
  const [searching, setSearching] = useState(false);
  const [searchError, setSearchError] = useState("");
  const [searchRetry, setSearchRetry] = useState(0);
  const generation = useRef(0);
  useEffect(() => {
    let active = true;
    generation.current++;
    setLoading(true);
    setServer(null);
    setItems([]);
    setError("");
    setNotice("");
    setConflict(false);
    setRowErrors({});
    setBusy(false);
    if (api)
      void api
        .items(assessmentId)
        .then((value) => {
          if (active) {
            setServer(value);
            setItems(value.items);
          }
        })
        .catch((reason) => {
          if (active) setError(messageOf(reason));
        })
        .finally(() => {
          if (active) setLoading(false);
        });
    else setLoading(false);
    return () => {
      active = false;
      generation.current++;
    };
  }, [api, assessmentId, reloadKey]);
  useEffect(() => {
    setFilters({ page: 0 });
    setResults(null);
  }, [assessmentId, workspaceId]);
  useEffect(() => {
    let active = true;
    setResults(null);
    setSearchError("");
    if (!session || !workspaceId || !canSearch || !canManage) return;
    setSearching(true);
    const timer = setTimeout(() => {
      void searchQuestions(baseUrl, session, workspaceId, {
        ...filters,
        lifecycle: filters.lifecycle === "APPROVED" ? "APPROVED" : "READY",
      })
        .then((value) => {
          if (active) setResults(value);
        })
        .catch((reason) => {
          if (active) setSearchError(messageOf(reason));
        })
        .finally(() => {
          if (active) setSearching(false);
        });
    }, 300);
    return () => {
      active = false;
      clearTimeout(timer);
    };
  }, [session, workspaceId, canSearch, canManage, filters, searchRetry]);
  const dirty = Boolean(
    server && JSON.stringify(payload(items)) !== JSON.stringify(payload(server.items)),
  );
  function update(next: AssessmentItem[]) {
    if (!canManage || busy || loading) return;
    setItems(next);
    setRowErrors({});
    setNotice("");
  }
  async function save() {
    if (!api || !server || !canManage || !dirty || busy) return;
    const current = generation.current;
    setBusy(true);
    setError("");
    setNotice("");
    setRowErrors({});
    try {
      const value = await api.saveItems(assessmentId, server.itemsVersion, payload(items));
      if (current !== generation.current) return;
      setServer(value);
      setItems(value.items);
      setConflict(false);
      onSaved?.();
      setNotice(
        `Đã lưu ${new Intl.NumberFormat("vi-VN").format(value.itemCount)} câu, tổng ${new Intl.NumberFormat("vi-VN").format(value.totalPoints)} điểm.`,
      );
    } catch (reason) {
      if (current !== generation.current) return;
      setError(
        reason instanceof ApiError && reason.status === 403
          ? "Bạn không có quyền lưu danh sách câu hỏi."
          : messageOf(reason),
      );
      if (reason instanceof ApiError) {
        setConflict(reason.status === 409);
        setRowErrors(
          Object.fromEntries(
            reason.fieldErrors.flatMap((e) => {
              const match = /^\/items\/(\d+)\/(questionId|questionVersion|points)$/.exec(e.field);
              return match ? [[Number(match[1]), e.message]] : [];
            }),
          ),
        );
      }
    } finally {
      if (current === generation.current) setBusy(false);
    }
  }
  return {
    session,
    workspaceId,
    canSearch,
    canManage,
    items,
    loading,
    loaded: server !== null,
    busy,
    error,
    notice,
    conflict,
    rowErrors,
    dirty,
    results,
    filters,
    searching,
    searchError,
    update,
    save,
    totals: compositionTotals(items),
    reload: () => setReloadKey((value) => value + 1),
    retrySearch: () => setSearchRetry((value) => value + 1),
    reset: () => {
      if (!busy && server) {
        setConflict(false);
        setItems(server.items);
        setRowErrors({});
        setError("");
        setNotice("");
      }
    },
    filter: (next: QuestionFilters) =>
      setFilters((current) => ({ ...current, ...next, page: next.page ?? 0 })),
  };
}
function payload(items: AssessmentItem[]) {
  return items.map(({ questionId, questionVersion, points }) => ({
    questionId,
    questionVersion,
    points,
  }));
}
function messageOf(reason: unknown) {
  return reason instanceof Error
    ? reason.message
    : "Không thể tải danh sách câu. Vui lòng thử lại.";
}
