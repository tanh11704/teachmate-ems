import { useEffect, useRef, useState } from "react";
import type { CaseDetail, ModerationApi, Page } from "./api";
import { failure } from "./presentation";

export function useModerationQueue<T>(
  load: (cursor?: string, signal?: AbortSignal) => Promise<Page<T>>,
) {
  const [items, setItems] = useState<T[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadingMore, setLoadingMore] = useState(false);
  const [error, setError] = useState<ReturnType<typeof failure> | null>(null);
  const [moreError, setMoreError] = useState("");
  const [revision, setRevision] = useState(0);
  const next = useRef<AbortController | null>(null);

  useEffect(() => {
    const controller = new AbortController();
    void load(undefined, controller.signal).then(
      (data) => {
        if (controller.signal.aborted) return;
        setItems(data.items);
        setCursor(data.nextCursor);
        setLoading(false);
      },
      (cause: unknown) => {
        if (controller.signal.aborted) return;
        setError(failure(cause));
        setLoading(false);
      },
    );
    return () => {
      controller.abort();
      next.current?.abort();
      next.current = null;
    };
  }, [load, revision]);

  function reload() {
    next.current?.abort();
    next.current = null;
    setLoadingMore(false);
    setMoreError("");
    setError(null);
    setLoading(true);
    setRevision((value) => value + 1);
  }

  async function loadMore() {
    if (!cursor || next.current) return;
    const controller = new AbortController();
    next.current = controller;
    setLoadingMore(true);
    setMoreError("");
    try {
      const data = await load(cursor, controller.signal);
      if (controller.signal.aborted) return;
      setItems((current) => [...current, ...data.items]);
      setCursor(data.nextCursor);
    } catch (cause) {
      if (controller.signal.aborted) return;
      const problem = failure(cause);
      if (problem.status === 403) setError(problem);
      else setMoreError(problem.message);
    } finally {
      if (next.current === controller) {
        next.current = null;
        setLoadingMore(false);
      }
    }
  }

  return { items, cursor, loading, loadingMore, error, moreError, reload, loadMore };
}

export function useCaseDetail(api: ModerationApi, id: string) {
  const [detail, setDetail] = useState<CaseDetail | null>(null);
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);

  useEffect(() => {
    const controller = new AbortController();
    void api.caseDetail(id, controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) setDetail(data);
      },
      (cause: unknown) => {
        if (!controller.signal.aborted) setError(failure(cause).message);
      },
    );
    return () => controller.abort();
  }, [api, id, revision]);

  return {
    detail,
    error,
    reload: () => {
      setDetail(null);
      setError("");
      setRevision((value) => value + 1);
    },
  };
}
