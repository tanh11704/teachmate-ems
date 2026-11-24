import { ApiError, type ApiFieldError } from "@teachmate/api-client";
import { useCallback, useEffect, useRef, useState } from "react";
import type {
  DirectoryKind,
  PlatformAdminAction,
  PlatformAdminApi,
  PlatformAdminActionPage,
} from "./api";
import { isForbidden, messageOf } from "./presentation";

export type Phase = "idle" | "loading" | "ready" | "error" | "forbidden";
type Filters = Record<string, string>;
type Row = { id: string; status: string };

export const minimumQueryLength = 2;

/**
 * Directory search with a client-side guard matching the backend rule (query of at least two
 * characters or a filter) and a generation counter so a slow earlier response never overwrites a
 * newer one.
 */
export function useDirectorySearch<T extends Row>(
  search: (filters: Record<string, string | number>) => Promise<T[]>,
  initial: Filters,
) {
  const [draft, setDraft] = useState<Filters>(initial);
  const [submitted, setSubmitted] = useState<Filters | null>(null);
  const [items, setItems] = useState<T[]>([]);
  const [phase, setPhase] = useState<Phase>("idle");
  const [error, setError] = useState("");
  const [fieldError, setFieldError] = useState("");
  const generation = useRef(0);

  const run = useCallback(
    (filters: Filters) => {
      const current = ++generation.current;
      setPhase("loading");
      setError("");
      search({ ...filters, limit: 20 }).then(
        (values) => {
          if (current !== generation.current) return;
          setItems(values);
          setPhase("ready");
        },
        (reason: unknown) => {
          if (current !== generation.current) return;
          if (isForbidden(reason)) setPhase("forbidden");
          else {
            setError(messageOf(reason, "Không thể tìm kiếm. Vui lòng thử lại."));
            setPhase("error");
          }
        },
      );
    },
    [search],
  );

  useEffect(
    () => () => {
      generation.current++;
    },
    [],
  );

  function submit() {
    const filters: Filters = {};
    for (const [key, value] of Object.entries(draft)) {
      const text = value.trim();
      if (text) filters[key] = text;
    }
    const hasFilter = Object.keys(filters).some((key) => key !== "q");
    if (!hasFilter && (filters.q ?? "").length < minimumQueryLength) {
      setFieldError(`Nhập ít nhất ${minimumQueryLength} ký tự hoặc chọn một bộ lọc.`);
      return;
    }
    setFieldError("");
    setSubmitted(filters);
    run(filters);
  }
  function retry() {
    if (submitted) run(submitted);
  }
  const patch = useCallback((id: string, status: string) => {
    setItems((values) => values.map((item) => (item.id === id ? { ...item, status } : item)));
  }, []);
  function update(key: string, value: string) {
    setDraft((values) => ({ ...values, [key]: value }));
    if (fieldError) setFieldError("");
  }
  return { draft, update, submit, retry, items, phase, error, fieldError, patch };
}

/** Loads a read-only scope view; `reload` re-fetches after a successful lock/unlock. */
export function useScope<T>(load: (id: string) => Promise<T>, id: string) {
  const [scope, setScope] = useState<T>();
  const [phase, setPhase] = useState<Phase>("loading");
  const [error, setError] = useState("");
  const [revision, setRevision] = useState(0);
  useEffect(() => {
    let active = true;
    setPhase((value) => (value === "ready" ? value : "loading"));
    setError("");
    load(id).then(
      (value) => {
        if (!active) return;
        setScope(value);
        setPhase("ready");
      },
      (reason: unknown) => {
        if (!active) return;
        if (isForbidden(reason)) setPhase("forbidden");
        else {
          setError(messageOf(reason, "Không thể tải phạm vi. Vui lòng thử lại."));
          setPhase("error");
        }
      },
    );
    return () => {
      active = false;
    };
  }, [load, id, revision]);
  const reload = useCallback(() => setRevision((value) => value + 1), []);
  return { scope, phase, error, reload };
}

/** Lock/unlock with a single in-flight request; server errors stay visible in the dialog. */
export function useLockAction(api: PlatformAdminApi) {
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const [fieldErrors, setFieldErrors] = useState<ApiFieldError[]>([]);
  const inFlight = useRef(false);
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);
  async function run(
    kind: DirectoryKind,
    id: string,
    lock: boolean,
    reason: string,
  ): Promise<PlatformAdminAction | undefined> {
    if (inFlight.current) return undefined;
    inFlight.current = true;
    setPending(true);
    setError("");
    setFieldErrors([]);
    try {
      return await api.changeLock(kind, id, lock, reason);
    } catch (cause: unknown) {
      if (mounted.current) {
        setError(messageOf(cause, "Không thể thực hiện thao tác. Vui lòng thử lại."));
        if (cause instanceof ApiError) setFieldErrors(cause.fieldErrors);
      }
      return undefined;
    } finally {
      inFlight.current = false;
      if (mounted.current) setPending(false);
    }
  }
  const reset = useCallback(() => {
    setError("");
    setFieldErrors([]);
  }, []);
  return { pending, error, fieldErrors, run, reset };
}

/** Paged audit history for one target, newest first. */
export function useActionHistory(
  api: PlatformAdminApi,
  target: { accountId?: string; workspaceId?: string },
  revision: number,
) {
  const { accountId, workspaceId } = target;
  const [items, setItems] = useState<PlatformAdminActionPage["items"]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [phase, setPhase] = useState<Phase>("loading");
  const [error, setError] = useState("");
  const [loadingMore, setLoadingMore] = useState(false);
  const generation = useRef(0);
  useEffect(() => {
    const current = ++generation.current;
    setPhase("loading");
    setError("");
    api.actions({ accountId, workspaceId, limit: 10 }).then(
      (page) => {
        if (current !== generation.current) return;
        setItems(page.items);
        setCursor(page.hasMore ? page.nextCursor : null);
        setPhase("ready");
      },
      (reason: unknown) => {
        if (current !== generation.current) return;
        if (isForbidden(reason)) setPhase("forbidden");
        else {
          setError(messageOf(reason, "Không thể tải lịch sử thao tác."));
          setPhase("error");
        }
      },
    );
    return () => {
      generation.current++;
    };
  }, [api, accountId, workspaceId, revision]);
  async function loadMore() {
    if (!cursor || loadingMore) return;
    const current = generation.current;
    setLoadingMore(true);
    setError("");
    try {
      const page = await api.actions({ accountId, workspaceId, limit: 10, cursor });
      if (current !== generation.current) return;
      setItems((values) => [...values, ...page.items]);
      setCursor(page.hasMore ? page.nextCursor : null);
    } catch (reason) {
      if (current === generation.current)
        setError(messageOf(reason, "Không thể tải thêm lịch sử."));
    } finally {
      if (current === generation.current) setLoadingMore(false);
    }
  }
  return { items, phase, error, loadingMore, hasMore: cursor !== null, loadMore };
}
