import { useEffect, useMemo, useRef, useState } from "react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { notificationApi, type Inbox, type Notice } from "./api";
export function useNotifications(session: LoginSession, tenantId: string, id?: string) {
  const api = useMemo(() => notificationApi(session, tenantId), [session, tenantId]);
  const [page, setPage] = useState(0);
  const [revision, setRevision] = useState(0);
  const [inbox, setInbox] = useState<Inbox | null>(null);
  const [detail, setDetail] = useState<Notice | null>(null);
  const [loading, setLoading] = useState(true);
  const [emailOptIn, setEmailOptIn] = useState(false);
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState("");
  const action = useRef<AbortController | null>(null);
  useEffect(() => {
    const request = new AbortController();
    setLoading(true);
    setBusy(false);
    setError("");
    setResult("");
    setInbox(null);
    setDetail(null);
    void Promise.all([
      api.preference(request.signal),
      id ? api.detail(id, request.signal) : api.inbox(page, request.signal),
    ])
      .then(([preference, data]) => {
        if (request.signal.aborted) return;
        setEmailOptIn(preference.emailOptIn);
        if ("items" in data) setInbox(data);
        else setDetail(data);
      })
      .catch((reason: unknown) => {
        if (!request.signal.aborted) setError(message(reason));
      })
      .finally(() => {
        if (!request.signal.aborted) setLoading(false);
      });
    return () => {
      request.abort();
      action.current?.abort();
    };
  }, [api, id, page, revision]);
  async function run(task: (signal: AbortSignal) => Promise<void>) {
    if (action.current && !action.current.signal.aborted) return;
    const request = new AbortController();
    action.current = request;
    setBusy(true);
    setResult("");
    try {
      await task(request.signal);
    } catch (reason) {
      if (!request.signal.aborted) setResult(message(reason));
    } finally {
      if (!request.signal.aborted) setBusy(false);
      request.abort();
    }
  }
  return {
    inbox,
    detail,
    loading,
    emailOptIn,
    error,
    busy,
    result,
    page,
    setPage,
    refresh: () => setRevision((value) => value + 1),
    savePreference: () =>
      run(async (signal) => {
        const saved = await api.savePreference(!emailOptIn, signal);
        if (signal.aborted) return;
        setEmailOptIn(saved.emailOptIn);
        setResult(
          saved.emailOptIn
            ? "Đã bật email cho các bài được giao từ bây giờ."
            : "Đã tắt email thông báo bài giao.",
        );
      }),
    markRead: () =>
      run(async (signal) => {
        if (!id) return;
        const saved = await api.read(id, signal);
        if (signal.aborted) return;
        setDetail(saved);
        setResult("Đã đánh dấu thông báo là đã đọc.");
      }),
  };
}
function message(reason: unknown) {
  if (reason instanceof ApiError && reason.status === 403)
    return "Bạn không có quyền xem thông báo. Vui lòng kiểm tra tư cách học sinh.";
  if (reason instanceof ApiError && reason.status === 404)
    return "Thông báo không tồn tại hoặc bạn không còn quyền xem.";
  return "Không thể tải hoặc cập nhật thông báo. Vui lòng thử lại.";
}
