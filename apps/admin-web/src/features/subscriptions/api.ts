import { requestApi } from "@teachmate/api-client";
import type { SubscriberKind } from "../plans/api";

export type SubscriptionStatus = "TRIAL" | "ACTIVE" | "PAUSED" | "EXPIRED" | "CANCELLED";
export type SubscriptionSummary = {
  id: string;
  workspaceId: string;
  planCode: string;
  planName: string;
  status: SubscriptionStatus;
  effectiveStatus: SubscriptionStatus;
  termStartsAt: string;
  termEndsAt: string;
  endedAt: string | null;
  revision: number;
};
export type SubscriptionInvoice = {
  id: string;
  subscriptionId: string;
  period: { startsAt: string; endsAt: string };
  status: "PENDING" | "PAID" | "VOID";
  amountVnd: number | null;
  paymentReference: string | null;
  note: string | null;
  recordedBy: string | null;
  recordedAt: string | null;
};
export type SubscriptionChange = {
  id: string;
  actorAccountId: string;
  changeType:
    | "TRIAL_STARTED"
    | "ACTIVATED"
    | "RENEWED"
    | "PAUSED"
    | "RESUMED"
    | "CANCELLED"
    | "EXPIRED"
    | "PAYMENT_RECORDED"
    | "INVOICE_VOIDED";
  fromStatus: SubscriptionStatus | null;
  toStatus: SubscriptionStatus;
  reason: string;
  previousValue: Record<string, unknown> | null;
  newValue: Record<string, unknown>;
  changedAt: string;
};
export type SubscriptionDetail = SubscriptionSummary & {
  invoices: SubscriptionInvoice[];
  changes: SubscriptionChange[];
};
export type WorkspaceSubscriptions = {
  workspace: { id: string; kind: SubscriberKind };
  open: SubscriptionDetail | null;
  history: SubscriptionSummary[];
};
export type TransitionType = "ACTIVATE" | "RENEW" | "PAUSE" | "RESUME" | "CANCEL";
export type StartInput = {
  action: "TRIAL" | "ACTIVATE";
  planCode: string;
  reason: string;
  termEndsAt?: string;
};
export type TransitionInput = {
  type: TransitionType;
  expectedRevision: number;
  reason: string;
  termEndsAt?: string;
};
export type PaymentInput = { paymentReference: string; amountVnd?: number; note?: string };
export type ActiveStudentMeterStatus = "CLOSED" | "PROVISIONAL" | "MISSING";
export type ActiveStudentMonth = {
  cycle: string;
  status: ActiveStudentMeterStatus;
  revision: number | null;
  ruleVersion: number | null;
  studentCount: number;
  computedAt: string;
};
export type ActiveStudentItem = { studentId: string; displayName: string | null };
export type ActiveStudentReconciliation = {
  cycle: string;
  latestRevision: number;
  recordedCount: number | null;
  recomputedCount: number;
  added: ActiveStudentItem[];
  removed: ActiveStudentItem[];
};
export type ActiveStudentPage = {
  cycle: string;
  status: ActiveStudentMeterStatus;
  items: ActiveStudentItem[];
  page: number;
  size: number;
  total: number;
};
export function subscriptionsApi(token: string) {
  const request = <T>(path: string, body?: unknown) =>
    requestApi<T>(
      import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080",
      `/api/v1/subscription${path}`,
      body === undefined
        ? { headers: { Authorization: `Bearer ${token}` } }
        : {
            method: "POST",
            headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
            body: JSON.stringify(body),
          },
    );
  return {
    reconcileActiveStudents: (workspaceId: string, month: string) =>
      request<ActiveStudentReconciliation>(
        `/workspaces/${encodeURIComponent(workspaceId)}/active-students/${encodeURIComponent(month)}/reconciliation`,
      ),
    reviseActiveStudents: (
      workspaceId: string,
      month: string,
      input: { expectedRevision: number; reason: string },
    ) =>
      request<ActiveStudentMonth>(
        `/workspaces/${encodeURIComponent(workspaceId)}/active-students/${encodeURIComponent(month)}/revisions`,
        input,
      ),
    activeStudentMonths: (workspaceId: string, from: string, to: string) =>
      request<{ items: ActiveStudentMonth[] }>(
        `/workspaces/${encodeURIComponent(workspaceId)}/active-students?${new URLSearchParams({ from, to })}`,
      ),
    activeStudents: (workspaceId: string, month: string, page: number) =>
      request<ActiveStudentPage>(
        `/workspaces/${encodeURIComponent(workspaceId)}/active-students/${encodeURIComponent(month)}/students?${new URLSearchParams({ page: String(page) })}`,
      ),
    workspaceSubscriptions: (id: string) =>
      request<WorkspaceSubscriptions>(`/workspaces/${encodeURIComponent(id)}/subscriptions`),
    subscription: (id: string) =>
      request<SubscriptionDetail>(`/subscriptions/${encodeURIComponent(id)}`),
    start: (id: string, input: StartInput) =>
      request<SubscriptionDetail>(`/workspaces/${encodeURIComponent(id)}/subscriptions`, input),
    transition: (id: string, input: TransitionInput) =>
      request<SubscriptionDetail>(`/subscriptions/${encodeURIComponent(id)}/transitions`, input),
    recordPayment: (id: string, invoiceId: string, input: PaymentInput) =>
      request<SubscriptionDetail>(
        `/subscriptions/${encodeURIComponent(id)}/invoices/${encodeURIComponent(invoiceId)}/payment`,
        input,
      ),
    voidInvoice: (id: string, invoiceId: string, input: { reason: string }) =>
      request<SubscriptionDetail>(
        `/subscriptions/${encodeURIComponent(id)}/invoices/${encodeURIComponent(invoiceId)}/void`,
        input,
      ),
  };
}
