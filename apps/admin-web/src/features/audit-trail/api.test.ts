import { ApiError } from "@teachmate/api-client";
import { afterEach, expect, it, vi } from "vitest";
import { auditTrailApi, type AuditTimelinePage } from "./api";
import { changedFields, dayStart, formatValue, hasKey, nextDayStart } from "./presentation";

afterEach(() => vi.unstubAllGlobals());

it("loads timeline via the shared client with encoded filters and an optional cursor", async () => {
  const page: AuditTimelinePage = { items: [], nextCursor: null, hasMore: false };
  const fetchMock = vi
    .fn<(url: string, init?: RequestInit) => Promise<Response>>()
    .mockImplementation(async () => Response.json({ success: true, data: page }));
  vi.stubGlobal("fetch", fetchMock);
  const api = auditTrailApi("test-token");
  expect(await api.timeline({ correlationId: "ref._-+&", targetId: "", tenantId: "  " })).toEqual(
    page,
  );
  await api.timeline({ correlationId: "ref" }, "a/+");
  const [firstUrl, init] = fetchMock.mock.calls[0];
  expect(new URL(firstUrl).pathname).toBe("/api/v1/admin/audit-trail");
  expect(new URL(firstUrl).search).toBe("?correlationId=ref._-%2B%26&limit=50");
  expect(init?.headers).toMatchObject({ Authorization: "Bearer test-token" });
  expect(Object.fromEntries(new URL(fetchMock.mock.calls[1][0]).searchParams)).toEqual({
    correlationId: "ref",
    limit: "50",
    cursor: "a/+",
  });
});

it.each([
  ['attachment; filename="audit-trail-20261204T120000Z.csv"', "audit-trail-20261204T120000Z.csv"],
  [null, "audit-trail.csv"],
])("exports a CSV Blob, with disposition %s", async (disposition, expected) => {
  const fetchMock = vi
    .fn<(url: string, init?: RequestInit) => Promise<Response>>()
    .mockResolvedValue(
      new Response("occurredAt,kind\r\n", {
        headers: disposition ? { "Content-Disposition": disposition } : {},
      }),
    );
  vi.stubGlobal("fetch", fetchMock);
  const filter = { targetId: "ROLE", from: "", limit: 50, cursor: "not-an-export-filter" };
  const result = await auditTrailApi("test-token").exportCsv(filter);
  expect(result.filename).toBe(expected);
  expect(await result.blob.text()).toBe("occurredAt,kind\r\n");
  const [url, init] = fetchMock.mock.calls[0];
  expect(new URL(url).pathname + new URL(url).search).toBe(
    "/api/v1/admin/audit-trail/export?targetId=ROLE",
  );
  expect(init?.headers).toMatchObject({ Authorization: "Bearer test-token", Accept: "text/csv" });
});

it.each([
  [
    422,
    "AUDIT_EXPORT_TOO_LARGE",
    "Kết quả vượt quá 10.000 dòng. Hãy thu hẹp khoảng thời gian hoặc điều kiện lọc.",
  ],
  [403, "ACCESS_DENIED", "Bạn không có quyền thực hiện thao tác này."],
])("preserves the server problem for export HTTP %s", async (status, code, detail) => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(
      Response.json(
        { code, detail },
        {
          status,
          headers: { "Content-Type": "application/problem+json" },
        },
      ),
    ),
  );
  const error = await auditTrailApi("test-token")
    .exportCsv({ correlationId: "ref" })
    .catch((reason: unknown) => reason);
  expect(error).toBeInstanceOf(ApiError);
  expect(error).toMatchObject({ status, code, message: detail });
});

it("includes changed, removed and added snapshot fields only", () => {
  expect(
    changedFields(
      { same: { ok: true }, change: 1, removed: null },
      {
        same: { ok: true },
        change: 2,
        added: [3],
      },
    ),
  ).toEqual([
    { key: "change", before: 1, after: 2 },
    { key: "removed", before: null, after: undefined },
    { key: "added", before: undefined, after: [3] },
  ]);
  expect(changedFields(null, { status: "ACTIVE" })).toEqual([
    { key: "status", before: undefined, after: "ACTIVE" },
  ]);
  expect([formatValue(null), formatValue(undefined), formatValue("mẫu"), formatValue([3])]).toEqual(
    ["—", "—", "mẫu", "[3]"],
  );
});

it("converts calendar days to Vietnam boundaries and requires a lookup key", () => {
  expect(dayStart("2026-12-04")).toBe("2026-12-04T00:00:00+07:00");
  expect(nextDayStart("2026-12-04")).toBe("2026-12-05T00:00:00+07:00");
  expect(nextDayStart("2026-12-31")).toBe("2027-01-01T00:00:00+07:00");
  expect(hasKey({ from: dayStart("2026-12-04"), targetId: " " })).toBe(false);
  expect(hasKey({ tenantId: "tenant" })).toBe(true);
});
