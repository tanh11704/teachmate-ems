import { ApiError } from "@teachmate/api-client";
import { useCallback, useEffect, useRef, useState } from "react";
import { auditTrailApi, type AuditTimelineItem, type AuditTrailFilter } from "./api";
import { hasKey, messageOf } from "./presentation";

export function useAuditTrail(token: string, filter: AuditTrailFilter | null) {
  const { correlationId, targetId, tenantId, from, to } = filter ?? {};
  const idle = !hasKey(filter);
  const [items, setItems] = useState<AuditTimelineItem[]>([]);
  const [nextCursor, setNextCursor] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [forbidden, setForbidden] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState("");
  const [exporting, setExporting] = useState(false);
  const [exportError, setExportError] = useState("");
  const generation = useRef(0);
  const pendingMore = useRef(false);
  const pendingExport = useRef(false);

  const failure = useCallback((reason: unknown) => {
    if (reason instanceof ApiError && reason.status === 403) setForbidden(true);
    else if (reason instanceof ApiError && reason.status === 422 && reason.fieldErrors.length)
      setFieldErrors(
        Object.fromEntries(reason.fieldErrors.map(({ field, message }) => [field, message])),
      );
    else setError(messageOf(reason));
  }, []);

  useEffect(() => {
    const current = ++generation.current;
    pendingMore.current = false;
    pendingExport.current = false;
    setItems([]);
    setNextCursor(null);
    setLoading(!idle);
    setLoadingMore(false);
    setForbidden(false);
    setFieldErrors({});
    setError("");
    setExporting(false);
    setExportError("");
    if (idle) return;

    void auditTrailApi(token)
      .timeline({ correlationId, targetId, tenantId, from, to })
      .then((page) => {
        if (generation.current !== current) return;
        setItems(page.items);
        setNextCursor(page.hasMore ? page.nextCursor : null);
      })
      .catch((reason: unknown) => {
        if (generation.current === current) failure(reason);
      })
      .finally(() => {
        if (generation.current === current) setLoading(false);
      });
    return () => {
      generation.current++;
    };
  }, [token, idle, correlationId, targetId, tenantId, from, to, failure]);

  async function loadMore() {
    if (!filter || idle || !nextCursor || loading || forbidden || pendingMore.current) return;
    const current = generation.current;
    pendingMore.current = true;
    setLoadingMore(true);
    setFieldErrors({});
    setError("");
    try {
      const page = await auditTrailApi(token).timeline(filter, nextCursor);
      if (generation.current !== current) return;
      setItems((previous) => [...previous, ...page.items]);
      setNextCursor(page.hasMore ? page.nextCursor : null);
    } catch (reason) {
      if (generation.current === current) failure(reason);
    } finally {
      if (generation.current === current) {
        pendingMore.current = false;
        setLoadingMore(false);
      }
    }
  }

  async function exportCsv() {
    if (!filter || idle || forbidden || pendingExport.current) return;
    const current = generation.current;
    pendingExport.current = true;
    setExporting(true);
    setExportError("");
    try {
      const file = await auditTrailApi(token).exportCsv(filter);
      if (generation.current === current) return file;
    } catch (reason) {
      if (generation.current === current) setExportError(messageOf(reason));
    } finally {
      if (generation.current === current) {
        pendingExport.current = false;
        setExporting(false);
      }
    }
  }

  return {
    idle,
    items,
    loading,
    loadingMore,
    forbidden,
    fieldErrors,
    error,
    hasMore: nextCursor !== null,
    loadMore,
    exporting,
    exportError,
    exportCsv,
  };
}
