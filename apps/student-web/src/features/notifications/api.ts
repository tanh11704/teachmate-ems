import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
export type NoticeKind = "ASSIGNMENT" | "MODERATION" | "RESULT";

export type Notice = {
  id: string;
  kind?: NoticeKind;
  title: string;
  body: string;
  createdAt: string;
  readAt: string | null;
  emailStatus: "SKIPPED" | "PENDING" | "SENT" | "FAILED";
  emailAttempts: number;
};
export type Inbox = { items: Notice[]; page: number; size: number; hasNext: boolean };
export type Preference = { emailOptIn: boolean };
export function notificationApi(session: LoginSession, tenantId: string) {
  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
  const headers = {
    Authorization: `Bearer ${session.accessToken}`,
    "X-Tenant-Id": tenantId,
    "Content-Type": "application/json",
  };
  const path = "/api/v1/notifications";
  return {
    inbox: (page: number, signal: AbortSignal) =>
      requestApi<Inbox>(baseUrl, `${path}?page=${page}&size=20`, { headers, signal }),
    detail: (id: string, signal: AbortSignal) =>
      requestApi<Notice>(baseUrl, `${path}/${encodeURIComponent(id)}`, { headers, signal }),
    read: (id: string, signal: AbortSignal) =>
      requestApi<Notice>(baseUrl, `${path}/${encodeURIComponent(id)}/read`, {
        method: "PUT",
        headers,
        signal,
      }),
    preference: (signal: AbortSignal) =>
      requestApi<Preference>(baseUrl, `${path}/email-preference`, { headers, signal }),
    savePreference: (emailOptIn: boolean, signal: AbortSignal) =>
      requestApi<Preference>(baseUrl, `${path}/email-preference`, {
        method: "PUT",
        headers,
        body: JSON.stringify({ emailOptIn }),
        signal,
      }),
  };
}
