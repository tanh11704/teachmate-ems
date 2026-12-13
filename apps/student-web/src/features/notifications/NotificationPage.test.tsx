// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { MemoryRouter } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { NotificationContent } from "./NotificationPage";
const api = vi.hoisted(() => ({
  inbox: vi.fn(),
  detail: vi.fn(),
  read: vi.fn(),
  preference: vi.fn(),
  savePreference: vi.fn(),
}));
vi.mock("./api", () => ({ notificationApi: () => api }));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "student", email: "test@example.invalid", avatarUrl: "", memberships: [] },
};
const notice = {
  id: "notice",
  title: "Bạn có bài được giao",
  body: "Nội dung an toàn",
  createdAt: "2026-11-27T00:00:00Z",
  readAt: null,
  emailStatus: "SKIPPED",
  emailAttempts: 0,
};
let container: HTMLDivElement, root: Root;
beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  api.inbox.mockResolvedValue({ items: [notice], page: 0, size: 20, hasNext: false });
  api.preference.mockResolvedValue({ emailOptIn: false });
  api.detail.mockResolvedValue(notice);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
async function render(id?: string) {
  await act(async () =>
    root.render(
      <MemoryRouter>
        <NotificationContent session={session} tenantId="personal" id={id} />
      </MemoryRouter>,
    ),
  );
}
function button(text: string) {
  return [...container.querySelectorAll("button")].find((item) => item.textContent === text)!;
}
it("shows safe inbox, scoped detail link and email off without sending", async () => {
  await render();
  expect(container.textContent).toContain("Email không được gửi");
  expect(container.querySelector('a[href="/notifications/notice"]')).not.toBeNull();
  expect(button("Bật email bài giao")).not.toBeNull();
  expect(api.savePreference).not.toHaveBeenCalled();
  expect(button("Trang sau").disabled).toBe(true);
});
it("requires an explicit opt-in click, prevents duplicate submission and reports success", async () => {
  await render();
  let resolve!: (value: object) => void;
  api.savePreference.mockReturnValue(
    new Promise((value) => {
      resolve = value;
    }),
  );
  await act(async () => button("Bật email bài giao").click());
  expect(button("Đang lưu…").disabled).toBe(true);
  expect(api.savePreference).toHaveBeenCalledTimes(1);
  await act(async () => resolve({ emailOptIn: true }));
  expect(container.textContent).toContain("Đã bật email");
  expect(button("Tắt email bài giao")).not.toBeNull();
});
it("renders empty, permission-denied and retry states", async () => {
  api.inbox.mockRejectedValueOnce(new ApiError(403, {}));
  await render();
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("không có quyền");
  api.inbox.mockResolvedValue({ items: [], page: 0, size: 20, hasNext: false });
  await act(async () => button("Thử lại").click());
  expect(container.textContent).toContain("Bạn đã bắt kịp mọi việc");
});
it("marks only an authorized detail read and reports a business error", async () => {
  await render("notice");
  api.read.mockRejectedValueOnce(new ApiError(404, {}));
  await act(async () => button("Đánh dấu đã đọc").click());
  expect(container.textContent).toContain("không còn quyền xem");
  api.read.mockResolvedValue({ ...notice, readAt: "2026-11-27T01:00:00Z" });
  await act(async () => button("Đánh dấu đã đọc").click());
  expect(button("Đã đọc").disabled).toBe(true);
});
it("shows loading until both preference and inbox have loaded", async () => {
  api.inbox.mockReturnValue(new Promise(() => {}));
  await render();
  expect(container.querySelector('[role="status"]')?.textContent).toContain("Đang tải");
  expect(container.querySelector('a[href="/notifications/notice"]')).toBeNull();
});
it("renders RESULT notice title, body and badge in inbox and detail", async () => {
  const resultNotice = {
    id: "result-notice",
    kind: "RESULT",
    title: "Điểm bài làm đã được cập nhật",
    body: "Giáo viên đã chấm lại một câu hỏi trong bài làm của bạn. Mở trang kết quả để xem điểm mới.",
    createdAt: "2026-12-13T05:00:00Z",
    readAt: null,
    emailStatus: "SKIPPED",
    emailAttempts: 0,
  };
  api.inbox.mockResolvedValueOnce({ items: [resultNotice], page: 0, size: 20, hasNext: false });
  await render();
  expect(container.textContent).toContain("Cập nhật điểm");
  expect(container.textContent).toContain("Điểm bài làm đã được cập nhật");
  expect(container.textContent).toContain(
    "Giáo viên đã chấm lại một câu hỏi trong bài làm của bạn.",
  );
  expect(container.textContent).toContain("Email không được gửi");

  api.detail.mockResolvedValueOnce(resultNotice);
  await render("result-notice");
  expect(container.textContent).toContain("Cập nhật điểm");
  expect(container.textContent).toContain("Điểm bài làm đã được cập nhật");
  expect(container.textContent).toContain(
    "Giáo viên đã chấm lại một câu hỏi trong bài làm của bạn.",
  );
});
