import { ApiError, requestApi, type ApiProblem } from "@teachmate/api-client";

export type AuditTrailFilter = {
  correlationId?: string;
  targetId?: string;
  tenantId?: string;
  from?: string;
  to?: string;
};

export type AuditSource =
  | "PLATFORM_ADMIN"
  | "ACCESS_CONTROL"
  | "MEMBERSHIP"
  | "PLAN"
  | "SUBSCRIPTION"
  | "ACTIVE_STUDENT"
  | "FEATURE_FLAG";

export type DeliveryStatus = "PENDING" | "FAILED" | "PUBLISHED" | "DEAD_LETTERED";

type AuditTimelineAction = {
  source: AuditSource;
  action: string;
  actor: { id: string; email: string | null };
  targetType: string;
  targetId: string;
  reason: string | null;
  previous: Record<string, unknown> | null;
  next: Record<string, unknown>;
};

type AuditTimelineEvent = {
  eventType: string;
  aggregateId: string;
  deliveryStatus: DeliveryStatus;
  attempts: number;
  publishedAt: string | null;
};

export type AuditTimelineItem = {
  id: string;
  occurredAt: string;
  correlationId: string | null;
  tenantId: string | null;
} & (
  | { kind: "ACTION"; action: AuditTimelineAction; event: null }
  | { kind: "EVENT"; action: null; event: AuditTimelineEvent }
);

export type AuditTimelinePage = {
  items: AuditTimelineItem[];
  nextCursor: string | null;
  hasMore: boolean;
};

const PATH = "/api/v1/admin/audit-trail";

function query(filter: AuditTrailFilter, cursor?: string, limit?: number) {
  const { correlationId, targetId, tenantId, from, to } = filter;
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries({
    correlationId,
    targetId,
    tenantId,
    from,
    to,
    limit,
    cursor,
  })) {
    if (value !== undefined && String(value).trim() !== "") params.set(key, String(value));
  }
  return params.size ? "?" + params.toString() : "";
}

function exportFilename(disposition: string | null) {
  const match = disposition?.match(/(?:^|;)\s*filename\s*=\s*(?:"([^"]*)"|([^;\s]+))/i);
  return (match?.[1] ?? match?.[2]) || "audit-trail.csv";
}

export function auditTrailApi(token: string) {
  const baseUrl = import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";
  const headers = { Authorization: `Bearer ${token}` };

  return {
    timeline: (filter: AuditTrailFilter, cursor?: string) =>
      requestApi<AuditTimelinePage>(baseUrl, PATH + query(filter, cursor, 50), { headers }),
    async exportCsv(filter: AuditTrailFilter) {
      const response = await fetch(baseUrl + PATH + "/export" + query(filter), {
        headers: { ...headers, Accept: "text/csv" },
      }).catch(() => {
        throw new ApiError(0, {
          code: "NETWORK_ERROR",
          detail: "Không thể kết nối máy chủ. Vui lòng thử lại.",
        });
      });
      if (!response.ok) {
        const body: unknown = await response.json().catch(() => null);
        const problem = body && typeof body === "object" ? (body as ApiProblem) : {};
        throw new ApiError(response.status, problem);
      }
      return {
        blob: await response.blob(),
        filename: exportFilename(response.headers.get("Content-Disposition")),
      };
    },
  };
}
