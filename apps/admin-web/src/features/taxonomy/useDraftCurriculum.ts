import { ApiError } from "@teachmate/api-client";
import { useEffect, useMemo, useRef, useState } from "react";
import { draftApi, type DraftApi } from "./api";

export type DraftLevel = "CHAPTER" | "LESSON" | "CONCEPT";
export const LEVEL_LABEL: Record<DraftLevel, string> = {
  CHAPTER: "chương",
  LESSON: "bài",
  CONCEPT: "kiến thức",
};

const readSubjects = (api: DraftApi, _id: string, signal: AbortSignal) => api.listSubjects(signal);
const readTree = (api: DraftApi, id: string, signal: AbortSignal) => api.getTree(id, signal);

export function useDraftCurriculum(token: string, tenantId: string, chosenId: string) {
  const api = useMemo(() => draftApi(token, tenantId), [token, tenantId]);
  const [listAttempt, setListAttempt] = useState(0);
  const [treeRevision, setTreeRevision] = useState(0);
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState("");
  const [actionError, setActionError] = useState("");
  const pending = useRef(false);
  const subjects = useLatest(api, "", listAttempt, readSubjects);
  const selected =
    subjects.data?.find((subject) => subject.id === chosenId) ?? subjects.data?.[0] ?? null;
  const tree = useLatest(api, selected?.id, treeRevision, readTree);
  const loadFailure = subjects.error ?? tree.error;

  /** One save at a time; the tree is reloaded afterwards because the server owns sibling order. */
  async function run(action: () => Promise<unknown>, success: string) {
    if (pending.current) return false;
    pending.current = true;
    setBusy(true);
    setNotice("");
    setActionError("");
    try {
      await action();
      setNotice(success);
      setTreeRevision((value) => value + 1);
      return true;
    } catch (reason) {
      setActionError(messageOf(reason, "Chưa lưu được. Hãy kiểm tra kết nối mạng rồi thử lại."));
      return false;
    } finally {
      pending.current = false;
      setBusy(false);
    }
  }

  return {
    subjects: subjects.data ?? [],
    selected,
    tree: tree.data,
    loadingSubjects: subjects.loading,
    loadingTree: tree.loading && !tree.data,
    loadError:
      loadFailure === undefined
        ? ""
        : messageOf(loadFailure, "Không tải được chương trình. Hãy kiểm tra kết nối mạng."),
    canRetry: !(loadFailure instanceof ApiError && [401, 403].includes(loadFailure.status)),
    retry() {
      setListAttempt((value) => value + 1);
      setTreeRevision((value) => value + 1);
    },
    busy,
    notice,
    actionError,
    clearMessages() {
      setNotice("");
      setActionError("");
    },
    add(level: DraftLevel, parentId: string | null, name: string) {
      const subjectId = selected?.id ?? "";
      return run(
        () =>
          level === "CONCEPT"
            ? api.addConcept(parentId ?? "", name)
            : api.addTopic(subjectId, parentId, name),
        `Đã thêm ${LEVEL_LABEL[level]} “${name.trim()}”.`,
      );
    },
    rename(level: DraftLevel, id: string, name: string) {
      return run(
        () => (level === "CONCEPT" ? api.renameConcept(id, name) : api.renameTopic(id, name)),
        `Đã lưu tên mới “${name.trim()}”.`,
      );
    },
  };
}

export type DraftCurriculum = ReturnType<typeof useDraftCurriculum>;

/** Drops responses of an earlier request, but keeps showing the same subject while it reloads. */
function useLatest<T>(
  api: DraftApi,
  id: string | undefined,
  revision: number,
  read: (api: DraftApi, id: string, signal: AbortSignal) => Promise<T>,
) {
  const query = useMemo(() => ({ api, id, revision }), [api, id, revision]);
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
        if (active)
          setResult((previous) => ({
            query,
            error,
            data: previous && previous.query.id === query.id ? previous.data : undefined,
          }));
      });
    return () => {
      active = false;
      controller.abort();
    };
  }, [query, read]);

  const current = result?.query === query ? result : undefined;
  return {
    data: result && result.query.id === id ? (result.data ?? null) : null,
    error: current && "error" in current ? current.error : undefined,
    loading: id !== undefined && !current,
  };
}

function messageOf(reason: unknown, fallback: string) {
  if (reason instanceof ApiError) {
    if (reason.status === 401) return "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.";
    if (reason.status === 403)
      return "Tài khoản chưa có quyền soạn chương trình chuẩn. Nếu vừa được cấp quyền, hãy đăng xuất rồi đăng nhập lại.";
    return reason.fieldErrors[0]?.message ?? reason.message;
  }
  return reason instanceof Error && reason.message ? reason.message : fallback;
}
