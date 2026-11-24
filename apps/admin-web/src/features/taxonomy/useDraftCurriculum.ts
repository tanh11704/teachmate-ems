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
    api,
    subjects: subjects.data ?? [],
    selected,
    tree: tree.data,
    loadingSubjects: subjects.loading && !subjects.data,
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
    /** Swaps a node with its neighbour; parentId is the lesson for concepts, else the chapter. */
    move(
      level: DraftLevel,
      node: { id: string; name: string },
      parentId: string | null,
      siblingIds: string[],
      offset: -1 | 1,
    ) {
      const ids = [...siblingIds];
      const from = ids.indexOf(node.id);
      const to = from + offset;
      if (from < 0 || to < 0 || to >= ids.length) return Promise.resolve(false);
      [ids[from], ids[to]] = [ids[to], ids[from]];
      return run(
        () =>
          level === "CONCEPT"
            ? api.reorderConcepts(parentId ?? "", ids)
            : api.reorderTopics(selected?.id ?? "", parentId, ids),
        `Đã chuyển ${LEVEL_LABEL[level]} “${node.name}” ${offset < 0 ? "lên trên" : "xuống dưới"}.`,
      );
    },
    setHidden(id: string, name: string, hidden: boolean) {
      return run(
        () => (hidden ? api.archiveConcept(id) : api.restoreConcept(id)),
        hidden
          ? `Đã ẩn “${name}”. Sau lần phát hành tới, giáo viên sẽ không thấy kiến thức này.`
          : `Đã hiện lại “${name}”.`,
      );
    },
    remove(level: DraftLevel, id: string, name: string) {
      return run(
        () => (level === "CONCEPT" ? api.deleteConcept(id) : api.deleteTopic(id)),
        `Đã xóa ${LEVEL_LABEL[level]} “${name}”.`,
      );
    },
    async createSubject(
      input: { name: string; gradeLevel: string; framework: string },
      onCreated: (id: string) => void,
    ) {
      let createdId = "";
      const saved = await run(async () => {
        createdId = (await api.createSubject(input)).id;
      }, `Đã thêm môn “${input.name.trim()}”.`);
      if (saved) {
        setListAttempt((value) => value + 1);
        onCreated(createdId);
      }
      return saved;
    },
  };
}

export type DraftCurriculum = ReturnType<typeof useDraftCurriculum>;

/** Drops responses of an earlier request, but keeps showing the same subject while it reloads. */
export function useLatest<T>(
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

export function messageOf(reason: unknown, fallback: string) {
  if (reason instanceof ApiError) {
    if (reason.status === 401) return "Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại.";
    if (reason.status === 403)
      return "Tài khoản chưa có quyền soạn chương trình chuẩn. Nếu vừa được cấp quyền, hãy đăng xuất rồi đăng nhập lại.";
    // The server wording still says "concept"; admins see the plain-language version.
    if (reason.code === "CURRICULUM_CONCEPT_IN_USE")
      return "Kiến thức này đang được dùng trong câu hỏi nên không xóa được. Bạn có thể bấm “Ẩn” để giáo viên không thấy nữa.";
    if (reason.code === "CURRICULUM_HAS_CHILDREN")
      return "Mục này vẫn còn nội dung bên trong. Hãy xóa các bài hoặc kiến thức bên trong trước.";
    return reason.fieldErrors[0]?.message ?? reason.message;
  }
  return reason instanceof Error && reason.message ? reason.message : fallback;
}
