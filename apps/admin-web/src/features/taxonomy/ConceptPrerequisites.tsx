import { useEffect, useMemo, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import { Dialog } from "@teachmate/ui";
import { useIsPresent } from "framer-motion";
import type { DraftApi, DraftLesson, ConceptLink, ConceptPrerequisites as Links } from "./api";

export function ConceptPrerequisites({
  api,
  target,
  lessons,
  canAuthor,
  onNavigate,
  onClose,
}: {
  api: DraftApi;
  target: { id: string; name: string };
  lessons: DraftLesson[];
  canAuthor: boolean;
  onNavigate: (target: { id: string; name: string }) => void;
  onClose: () => void;
}) {
  const present = useIsPresent();
  const state = usePrerequisites(api, target.id, present);
  const [selected, setSelected] = useState("");
  const [notice, setNotice] = useState("");
  const concepts = lessons.flatMap((lesson) =>
    lesson.concepts.map((c) => ({ ...c, lessonId: lesson.id })),
  );
  const candidates = concepts.filter(
    (c) =>
      c.id !== target.id &&
      c.status === "ACTIVE" &&
      !state.data?.prerequisites.some((p) => p.id === c.id),
  );
  const targetActive = concepts.find((c) => c.id === target.id)?.status === "ACTIVE";
  const disabled = !present || state.busy || state.loading;
  function links(title: string, items: ConceptLink[], removable: boolean) {
    return (
      <section className="mt-4" aria-label={title}>
        <h3 className="font-semibold">{title}</h3>
        {!items.length ? (
          <p className="text-muted">Chưa có quan hệ.</p>
        ) : (
          <ul>
            {items.map((item) => (
              <li key={item.id} className="flex items-center gap-3 py-2">
                <button
                  type="button"
                  className="text-brand underline"
                  disabled={disabled}
                  onClick={() => onNavigate(item)}
                >
                  {item.name}
                </button>
                <span className="text-muted text-sm">{item.lessonName}</span>
                {item.status === "ARCHIVED" && <span className="text-muted">đã ẩn</span>}
                {removable && canAuthor && (
                  <button
                    type="button"
                    disabled={disabled}
                    className={button}
                    aria-label={`Xóa tiên quyết ${item.name}`}
                    onClick={() => {
                      setNotice("");
                      void state.remove(item.id).then((saved) => {
                        if (saved) setNotice("Đã xóa tiên quyết.");
                      });
                    }}
                  >
                    Xóa
                  </button>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>
    );
  }
  return (
    <Dialog title={`Tiên quyết: ${target.name}`} panel onClose={onClose} busy={state.busy}>
      <p role="status">{notice}</p>
      {state.loading && <p role="status">Đang tải tiên quyết…</p>}
      {state.error && (
        <div role="alert" className="text-danger">
          <p>{state.error}</p>
          {state.canRetry && (
            <button
              type="button"
              className={button}
              disabled={!present || state.busy}
              onClick={state.retry}
            >
              Thử lại
            </button>
          )}
        </div>
      )}
      {state.data && (
        <>
          {links("Cần học trước", state.data.prerequisites, true)}
          {links("Mở khóa", state.data.dependents, false)}
          {canAuthor && targetActive && (
            <form
              className="mt-4"
              onSubmit={(event) => {
                event.preventDefault();
                if (selected && candidates.some((c) => c.id === selected)) {
                  setNotice("");
                  void state.add(selected).then((saved) => {
                    if (saved) {
                      setSelected("");
                      setNotice("Đã thêm tiên quyết.");
                    }
                  });
                }
              }}
            >
              <label htmlFor="prerequisite-picker">Chọn kiến thức cần học trước</label>
              <select
                id="prerequisite-picker"
                className="border-line bg-paper mt-2 min-h-11 w-full rounded border p-2"
                value={selected}
                disabled={disabled}
                onChange={(event) => setSelected(event.target.value)}
              >
                <option value="">Chọn kiến thức…</option>
                {lessons
                  .filter((lesson) => candidates.some((c) => c.lessonId === lesson.id))
                  .map((lesson) => (
                    <optgroup key={lesson.id} label={lesson.name}>
                      {candidates
                        .filter((c) => c.lessonId === lesson.id)
                        .map((c) => (
                          <option key={c.id} value={c.id}>
                            {c.name}
                          </option>
                        ))}
                    </optgroup>
                  ))}
              </select>
              {!candidates.length && (
                <p className="text-muted">Không còn kiến thức có thể chọn trong môn này.</p>
              )}
              <button type="submit" className={`${button} mt-2`} disabled={disabled || !selected}>
                {state.busy ? "Đang lưu…" : "Thêm tiên quyết"}
              </button>
            </form>
          )}
        </>
      )}
    </Dialog>
  );
}
const button = "border-line bg-paper min-h-11 rounded border px-3 py-2 disabled:opacity-50";

function usePrerequisites(api: DraftApi, id: string, enabled: boolean) {
  const [attempt, setAttempt] = useState(0);
  const query = useMemo(() => ({ api, id, attempt }), [api, id, attempt]);
  const [result, setResult] = useState<{
    query: typeof query;
    data?: Links;
    error?: unknown;
  } | null>(null);
  const [mutation, setMutation] = useState<{ query: typeof query; error?: unknown } | null>(null);
  const active = useRef<object | null>(null);
  useEffect(() => {
    if (!enabled) return;
    active.current = query;
    const controller = new AbortController();
    void query.api.getPrerequisites(query.id, controller.signal).then(
      (data) => {
        if (active.current === query) setResult({ query, data });
      },
      (error) => {
        if (active.current === query) setResult({ query, error });
      },
    );
    return () => {
      active.current = null;
      controller.abort();
    };
  }, [query, enabled]);
  const current = result?.query === query ? result : null;
  const busy = mutation?.query === query && !("error" in mutation);
  const error = mutation?.query === query && "error" in mutation ? mutation.error : current?.error;
  const status = error instanceof ApiError ? error.status : 0;
  const message = !error
    ? ""
    : status === 401
      ? "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
      : status === 403
        ? "Bạn không có quyền thực hiện thao tác này."
        : error instanceof Error
          ? error.message
          : "Không thể tải tiên quyết. Vui lòng thử lại.";
  const pending = useRef(false);
  async function mutate(prerequisiteId: string, remove: boolean) {
    if (!enabled || pending.current) return false;
    pending.current = true;
    setMutation({ query });
    try {
      await (remove
        ? api.removePrerequisite(id, prerequisiteId)
        : api.addPrerequisite(id, prerequisiteId));
      if (active.current !== query) return false;
      setMutation(null);
      setAttempt((value) => value + 1);
      return true;
    } catch (error: unknown) {
      if (active.current === query) setMutation({ query, error });
      return false;
    } finally {
      pending.current = false;
    }
  }
  return {
    data: current?.data,
    loading: !current,
    busy,
    error: message,
    canRetry: status !== 401 && status !== 403,
    retry: () => setAttempt((value) => value + 1),
    add: (value: string) => mutate(value, false),
    remove: (value: string) => mutate(value, true),
  };
}
