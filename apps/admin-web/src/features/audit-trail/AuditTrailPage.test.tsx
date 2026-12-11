// @vitest-environment jsdom
import { ApiError } from "@teachmate/api-client";
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { MemoryRouter, useLocation, useNavigate } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { AuditTimelineItem, AuditTimelinePage } from "./api";
import { AuditTrailPage } from "./AuditTrailPage";

const mocks = vi.hoisted(() => ({ timeline: vi.fn(), searchTenants: vi.fn(), fetch: vi.fn() }));
vi.mock("./api", async (original) => {
  const api = await original<typeof import("./api")>();
  return {
    auditTrailApi: (token: string) => ({ ...api.auditTrailApi(token), timeline: mocks.timeline }),
  };
});
vi.mock("../platform-admin/api", () => ({ platformAdminApi: () => mocks }));
const base = { occurredAt: "2026-12-04T01:00:00Z", tenantId: "tenant", correlationId: "follow" };
const action: AuditTimelineItem = {
  ...base,
  id: "action",
  kind: "ACTION",
  event: null,
  action: {
    source: "PLATFORM_ADMIN",
    action: "TENANT_LOCKED",
    actor: { id: "admin", email: "admin@example.test" },
    reason: "Kiểm tra bất thường",
    targetType: "WORKSPACE",
    targetId: "tenant",
    previous: { status: "ACTIVE" },
    next: { status: "SUSPENDED" },
  },
};
const event: AuditTimelineItem = {
  ...base,
  id: "event",
  kind: "EVENT",
  action: null,
  event: {
    eventType: "TenantLocked",
    aggregateId: "tenant",
    attempts: 2,
    deliveryStatus: "FAILED",
    publishedAt: null,
  },
};
const page = (items: AuditTimelineItem[] = [], cursor: string | null = null) => ({
  items,
  nextCursor: cursor,
  hasMore: !!cursor,
});

let root: Root;
let host: HTMLDivElement;
let search: string;
let navigate: ReturnType<typeof useNavigate>;

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  vi.stubGlobal("fetch", mocks.fetch);
  mocks.timeline.mockResolvedValue(page());
  host = document.body.appendChild(document.createElement("div"));
  root = createRoot(host);
});
afterEach(async () => {
  await act(async () => root.unmount());
  host.remove();
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

function Route() {
  search = useLocation().search;
  navigate = useNavigate();
  return <AuditTrailPage token="test-token" />;
}
async function render(query = "?correlationId=x") {
  await act(async () =>
    root.render(
      <MemoryRouter initialEntries={[`/audit-trail${query}`]}>
        <Route />
      </MemoryRouter>,
    ),
  );
}
const button = (label: string) =>
  [...host.querySelectorAll("button")].find((el) => el.textContent === label)!;
const click = (label: string) => act(async () => button(label).click());
const input = (id: string) => host.querySelector<HTMLInputElement>(`#trace-${id}`)!;
const alert = () => host.querySelector('[role="alert"]')?.textContent;
const filter = (correlationId: string) => expect.objectContaining({ correlationId });

it("rejects blank filters without a timeline request", async () => {
  await render("");
  expect(button("Tải CSV").disabled).toBe(true);
  expect(mocks.timeline).not.toHaveBeenCalled();
  input("correlationId").value = "   ";
  await click("Tra cứu");
  expect(alert()).toBe("Hãy nhập mã truy vết, mã đối tượng hoặc chọn tenant để tra cứu.");
  expect(mocks.timeline).not.toHaveBeenCalled();
});

it("renders actions in Vietnam time and appends the event page", async () => {
  mocks.timeline.mockResolvedValueOnce(page([action], "more")).mockResolvedValueOnce(page([event]));
  await render();
  expect(mocks.timeline).toHaveBeenCalledWith(filter("x"));
  const article = host.querySelector("article")!;
  for (const text of ["admin@example.test", "Kiểm tra bất thường", "ACTIVE → SUSPENDED", "08:00"]) {
    expect(article.textContent).toContain(text);
  }
  await click("Tải thêm");
  expect(mocks.timeline).toHaveBeenLastCalledWith(filter("x"), "more");
  expect(host.querySelectorAll("article")).toHaveLength(2);
  expect(host.textContent).toContain("Gửi lỗi, sẽ thử lại · Số lần thử: 2");
});

it("shows permission denied for 403", async () => {
  mocks.timeline.mockRejectedValue(new ApiError(403, {}));
  await render();
  expect(alert()).toBe("Bạn không có quyền xem truy vết hệ thống.");
});

it("trims URL values, sends Vietnam date boundaries and associates 422 with the field", async () => {
  const message = "Ngày bắt đầu không hợp lệ.";
  mocks.timeline.mockRejectedValue(
    new ApiError(422, { errors: [{ field: "/from", code: "RANGE", message }] }),
  );
  await render("");
  input("correlationId").value = "  it-ref  ";
  input("targetId").value = "  ROLE_A ";
  input("from").value = "2026-12-04";
  input("to").value = "2026-12-05";
  await click("Tra cứu");
  expect(search).toBe("?correlationId=it-ref&targetId=ROLE_A&from=2026-12-04&to=2026-12-05");
  const dates = { from: "2026-12-04T00:00:00+07:00", to: "2026-12-06T00:00:00+07:00" };
  expect(mocks.timeline).toHaveBeenLastCalledWith(expect.objectContaining(dates));
  const errorId = input("from").getAttribute("aria-describedby")!;
  expect(document.getElementById(errorId)?.textContent).toBe(message);
});

it("searches tenants and applies the chosen tenant ID", async () => {
  vi.useFakeTimers();
  mocks.searchTenants.mockResolvedValue([{ id: "tenant", name: "Trường thử", slug: "truong-thu" }]);
  await render("");
  await act(async () => {
    const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")?.set;
    setter!.call(input("tenant"), "  trường ");
    input("tenant").dispatchEvent(new Event("input", { bubbles: true }));
  });
  await act(async () => vi.advanceTimersByTimeAsync(250));
  expect(mocks.searchTenants).toHaveBeenCalledWith({ q: "trường", limit: 10 });
  await click("Trường thử · truong-thu");
  expect(search).toBe("?tenantId=tenant");
  expect(mocks.timeline).toHaveBeenLastCalledWith(expect.objectContaining({ tenantId: "tenant" }));
  await click("Bỏ tenant");
  expect(search).toBe("");
});

it("pivots to the item's correlation and ignores a stale response after Back", async () => {
  let resolve!: (value: AuditTimelinePage) => void;
  const pending = new Promise<AuditTimelinePage>((done) => {
    resolve = done;
  });
  mocks.timeline.mockResolvedValueOnce(page([action])).mockReturnValueOnce(pending);
  await render();
  await click("Lọc theo mã này");
  expect(search).toBe("?correlationId=follow");
  expect(mocks.timeline).toHaveBeenLastCalledWith(filter("follow"));
  expect(host.querySelector('[role="status"]')?.textContent).toBe("Đang tải truy vết…");
  await act(async () => navigate(-1));
  await act(async () => resolve(page([event])));
  expect(input("correlationId").value).toBe("x");
  expect(host.textContent).toContain("Không có bản ghi trong khoảng thời gian này.");
});

it("downloads with the server filename and revokes the object URL", async () => {
  vi.useFakeTimers();
  const filename = "audit-trail-20261204.csv";
  const headers = { "Content-Disposition": `attachment; filename="${filename}"` };
  mocks.fetch.mockResolvedValue(new Response("kind\r\n", { headers }));
  const create = vi.fn<(blob: Blob) => string>(() => "blob:trail");
  const revoke = vi.fn();
  vi.stubGlobal(
    "URL",
    Object.assign(class extends URL {}, { createObjectURL: create, revokeObjectURL: revoke }),
  );
  const download = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (
    this: HTMLAnchorElement,
  ) {
    expect(this.download).toBe(filename);
    expect(this.href).toBe("blob:trail");
  });
  await render();
  await click("Tải CSV");
  expect(download).toHaveBeenCalledOnce();
  expect(await create.mock.calls[0][0].text()).toBe("kind\r\n");
  await act(async () => vi.advanceTimersByTimeAsync(1000));
  expect(revoke).toHaveBeenCalledWith("blob:trail");
});

it("shows the server message for an oversized export", async () => {
  const detail = "Hãy thu hẹp bộ lọc.";
  const body = JSON.stringify({ code: "AUDIT_EXPORT_TOO_LARGE", detail });
  mocks.fetch.mockResolvedValue(new Response(body, { status: 422 }));
  await render();
  await click("Tải CSV");
  expect(alert()).toBe(detail);
});
