import { useEffect, useMemo, useRef, useState } from "react";
import {
  ApiError,
  notificationPreferencesApi,
  type NotificationPreference,
} from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
export function useNotificationPreferences(session: LoginSession, tenantId: string) {
  const api = useMemo(
    () =>
      notificationPreferencesApi(
        import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
        session.accessToken,
        tenantId,
      ),
    [session.accessToken, tenantId],
  );
  const [values, setValues] = useState<NotificationPreference[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [pending, setPending] = useState(false);
  const [result, setResult] = useState("");
  const [revision, setRevision] = useState(0);
  const action = useRef<AbortController | null>(null);
  useEffect(() => {
    const request = new AbortController();
    setLoading(true);
    setError("");
    setResult("");
    setValues([]);
    setPending(false);
    void api
      .get(request.signal)
      .then((data) => {
        if (!request.signal.aborted) setValues(data);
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
  }, [api, revision]);
  async function save(value: NotificationPreference) {
    if (action.current && !action.current.signal.aborted) return;
    const request = new AbortController();
    action.current = request;
    setPending(true);
    setResult("");
    try {
      const saved = await api.save(value, request.signal);
      if (!request.signal.aborted) {
        setValues((rows) => rows.map((row) => (row.type === saved.type ? saved : row)));
        setResult("Đã lưu tùy chọn thông báo cho tài khoản.");
      }
    } catch (reason) {
      if (!request.signal.aborted) setResult(message(reason));
    } finally {
      if (!request.signal.aborted) setPending(false);
      request.abort();
    }
  }
  return { values, loading, error, pending, result, save, reload: () => setRevision((n) => n + 1) };
}
function message(reason: unknown) {
  if (reason instanceof ApiError && reason.status === 403)
    return "Bạn không có quyền thay đổi tùy chọn. Vui lòng kiểm tra tư cách thành viên.";
  return "Không thể tải hoặc lưu tùy chọn. Vui lòng thử lại.";
}
