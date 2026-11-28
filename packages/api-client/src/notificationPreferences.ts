import { requestApi } from "./index";
export type NotificationType = "ASSIGNMENT" | "RESULT" | "RISK" | "REPORT";
export type NotificationPreference = { type: NotificationType; inApp: boolean; email: boolean };
export function notificationPreferencesApi(baseUrl: string, accessToken: string, tenantId: string) {
  const headers = {
    Authorization: `Bearer ${accessToken}`,
    "X-Tenant-Id": tenantId,
    "Content-Type": "application/json",
  };
  return {
    get: (signal: AbortSignal) =>
      requestApi<NotificationPreference[]>(baseUrl, "/api/v1/notifications/preferences", {
        headers,
        signal,
      }),
    save: (value: NotificationPreference, signal: AbortSignal) =>
      requestApi<NotificationPreference>(
        baseUrl,
        `/api/v1/notifications/preferences/${value.type}`,
        {
          method: "PUT",
          headers,
          signal,
          body: JSON.stringify({ inApp: value.inApp, email: value.email }),
        },
      ),
  };
}
