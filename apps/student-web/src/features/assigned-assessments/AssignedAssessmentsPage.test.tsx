// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { AssignedAssessmentsPage } from "./AssignedAssessmentsPage";
import type { StudentAssignment, StudentAssignmentPage } from "./api";
import { dateTime } from "./format";

const mocks = vi.hoisted(() => ({
  list: vi.fn(),
  useAuthSession: vi.fn(),
  apiFactory: vi.fn(),
}));
vi.mock("@teachmate/auth/react", () => ({ useAuthSession: mocks.useAuthSession }));
vi.mock("./api", () => ({ assignedAssessmentApi: mocks.apiFactory }));

const item: StudentAssignment = {
  assignmentId: "fractions",
  classroomId: "math",
  classroomName: "Lớp 7A",
  subject: "Toán",
  title: "Ôn tập phân số",
  assessmentType: "HOMEWORK",
  opensAt: "2026-11-29T12:00:00Z",
  closesAt: new Date(Date.now() + 3600_000).toISOString(),
  durationSeconds: 0,
  maxAttempts: 3,
  attemptsUsed: 1,
  attemptsRemaining: 2,
  status: "OPEN",
  startable: true,
};
const session: LoginSession = {
  accessToken: "test-access",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "student",
    email: "test@example.invalid",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "staff-tenant",
        workspaceName: "Nhân sự",
        workspaceType: "ORGANIZATION",
        roles: ["REVIEWER"],
        permissions: ["ASSESSMENT_READ"],
      },
      {
        workspaceId: "personal",
        workspaceName: "Cá nhân",
        workspaceType: "PERSONAL",
        roles: ["STUDENT"],
        permissions: ["ASSESSMENT_READ"],
      },
    ],
  },
};

function page(items: StudentAssignment[], overrides: Partial<StudentAssignmentPage> = {}) {
  return {
    items,
    page: 0,
    size: 10,
    totalItems: items.length,
    totalPages: items.length ? 1 : 0,
    hasNext: false,
    ...overrides,
  };
}

beforeEach(() => {
  vi.resetAllMocks();
  mocks.useAuthSession.mockReturnValue({ session });
  mocks.apiFactory.mockReturnValue({ list: mocks.list });
  mocks.list.mockResolvedValue(page([item]));
});
afterEach(cleanup);

it("uses the student membership and shows only assignment metadata without a start action", async () => {
  const privateFixture = { ...item, groupLabel: "Nhóm cần hỗ trợ", kind: "SUPPLEMENTARY" };
  mocks.list.mockResolvedValue(page([privateFixture]));
  render(<AssignedAssessmentsPage />);
  const card = await screen.findByRole("article");

  expect(mocks.apiFactory).toHaveBeenCalledWith(session, "personal");
  expect(mocks.list).toHaveBeenCalledWith("OPEN", 0, expect.any(AbortSignal));
  expect(within(card).getByRole("heading", { name: item.title })).toBeTruthy();
  expect(within(card).getByText("Lớp 7A · Toán")).toBeTruthy();
  expect(within(card).getByText(dateTime(item.closesAt)).getAttribute("datetime")).toBe(
    item.closesAt,
  );
  expect(within(card).getByText("Không giới hạn thời gian")).toBeTruthy();
  expect(within(card).getByText("Còn 2/3 lượt")).toBeTruthy();
  expect(within(card).getByText("Đang mở")).toBeTruthy();
  expect(within(card).getByText("Sắp hết hạn")).toBeTruthy();
  expect(card.textContent).not.toMatch(/Nhóm cần hỗ trợ|bổ sung/);
  expect(within(card).queryByRole("link")).toBeNull();
  expect(within(card).queryByRole("button")).toBeNull();
});

it("paginates within a tab and resets to page zero for keyboard tab changes", async () => {
  mocks.list
    .mockResolvedValueOnce(page([item], { totalItems: 11, totalPages: 2, hasNext: true }))
    .mockResolvedValueOnce(
      page([{ ...item, title: "Bài ở trang sau" }], { page: 1, totalItems: 11, totalPages: 2 }),
    )
    .mockResolvedValueOnce(page([{ ...item, status: "UPCOMING", startable: false }]));

  render(<AssignedAssessmentsPage />);
  await screen.findByText("Trang 1/2");
  const previous = screen.getByRole<HTMLButtonElement>("button", { name: "Trang trước" });
  const next = screen.getByRole<HTMLButtonElement>("button", { name: "Trang sau" });
  expect(previous.disabled).toBe(true);
  expect(next.disabled).toBe(false);
  fireEvent.click(next);
  await screen.findByRole("heading", { name: "Bài ở trang sau" });
  expect(screen.getByText("Trang 2/2")).toBeTruthy();
  expect(screen.getByRole<HTMLButtonElement>("button", { name: "Trang trước" }).disabled).toBe(
    false,
  );
  expect(screen.getByRole<HTMLButtonElement>("button", { name: "Trang sau" }).disabled).toBe(true);

  fireEvent.keyDown(screen.getByRole("tab", { name: "Đang mở" }), { key: "ArrowRight" });
  const tab = screen.getByRole("tab", { name: "Sắp mở", selected: true });
  expect(document.activeElement).toBe(tab);
  expect(tab.getAttribute("tabindex")).toBe("0");
  const panel = screen.getByRole("tabpanel", { name: "Sắp mở" });
  expect(tab.getAttribute("aria-controls")).toBe(panel.id);
  expect(await within(panel).findByText("Mở lúc")).toBeTruthy();
  expect(within(panel).getByText(dateTime(item.opensAt)).getAttribute("datetime")).toBe(
    item.opensAt,
  );
  expect(within(panel).getByText("Hạn chót")).toBeTruthy();
  expect(mocks.list.mock.calls.map(([status, page]) => [status, page])).toEqual([
    ["OPEN", 0],
    ["OPEN", 1],
    ["UPCOMING", 0],
  ]);
});

it("disables paging while loading and returns to page zero when results shrink", async () => {
  let finish!: (data: StudentAssignmentPage) => void;
  mocks.list
    .mockResolvedValueOnce(page([item], { totalItems: 11, totalPages: 2, hasNext: true }))
    .mockReturnValueOnce(new Promise<StudentAssignmentPage>((resolve) => (finish = resolve)))
    .mockResolvedValueOnce(page([]));
  render(<AssignedAssessmentsPage />);
  await screen.findByText("Trang 1/2");
  const next = screen.getByRole<HTMLButtonElement>("button", { name: "Trang sau" });
  fireEvent.click(next);
  expect(next.disabled).toBe(true);
  expect(screen.getByText("Đang tải bài được giao…")).toBeTruthy();
  await act(async () => finish(page([], { page: 1 })));
  expect(await screen.findByText("Hiện chưa có bài nào đang mở")).toBeTruthy();
  expect(screen.getByText("Trang 1/1")).toBeTruthy();
  expect(mocks.list.mock.calls.map(([, page]) => page)).toEqual([0, 1, 0]);
});

it("shows distinct completed and missed badges in the same tab without a reopen action", async () => {
  mocks.list.mockResolvedValueOnce(page([])).mockResolvedValueOnce(
    page([
      { ...item, status: "COMPLETED", startable: false },
      { ...item, assignmentId: "missed", status: "MISSED", startable: false },
    ]),
  );
  render(<AssignedAssessmentsPage />);
  fireEvent.click(screen.getByRole("tab", { name: "Đã làm / Đã kết thúc" }));
  const [completed, missed] = await screen.findAllByRole("article");
  expect(within(completed).getByText("Đã làm")).toBeTruthy();
  expect(within(missed).getByText("Đã hết hạn")).toBeTruthy();
  expect(within(missed).getByText("Bài đã hết hạn và không thể mở lại.")).toBeTruthy();
  expect(within(missed).queryByRole("button")).toBeNull();
  expect(within(missed).queryByRole("link")).toBeNull();
});

it("describes empty results for each tab", async () => {
  mocks.list.mockResolvedValue(page([]));
  render(<AssignedAssessmentsPage />);
  expect(await screen.findByText("Hiện chưa có bài nào đang mở")).toBeTruthy();
  fireEvent.click(screen.getByRole("tab", { name: "Sắp mở" }));
  expect(await screen.findByText("Chưa có bài nào sắp mở")).toBeTruthy();
  fireEvent.click(screen.getByRole("tab", { name: "Đã làm / Đã kết thúc" }));
  expect(await screen.findByText("Chưa có bài đã làm hoặc đã kết thúc")).toBeTruthy();
});

it("supports retry on an API error and announces loading", async () => {
  mocks.list.mockRejectedValueOnce(new ApiError(500, {}));
  let finish!: (data: StudentAssignmentPage) => void;
  mocks.list.mockReturnValueOnce(
    new Promise<StudentAssignmentPage>((resolve) => (finish = resolve)),
  );
  render(<AssignedAssessmentsPage />);
  expect((await screen.findByRole("alert")).textContent).toContain("Không thể tải danh sách");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  expect(screen.getByText("Đang tải bài được giao…")).toBeTruthy();
  expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
  await act(async () => finish(page([item])));
  expect(screen.getByText(item.title)).toBeTruthy();
});

it("shows permission-denied without retrying a server 403", async () => {
  mocks.list.mockRejectedValue(new ApiError(403, {}));
  render(<AssignedAssessmentsPage />);
  expect((await screen.findByRole("alert")).textContent).toContain("không có quyền xem bài");
  expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
});

it("requires ASSESSMENT_READ and STUDENT in the same membership", () => {
  mocks.useAuthSession.mockReturnValue({
    session: {
      ...session,
      user: {
        ...session.user,
        memberships: [
          session.user.memberships[0],
          { ...session.user.memberships[1], permissions: ["OWN_PROGRESS_READ"] },
        ],
      },
    },
  });
  render(<AssignedAssessmentsPage />);
  expect(screen.getByRole("alert").textContent).toContain("Bạn cần tư cách học sinh");
  expect(mocks.list).not.toHaveBeenCalled();
});

it("aborts a stale request and ignores its results after switching tabs", async () => {
  let finish!: (data: StudentAssignmentPage) => void;
  mocks.list
    .mockReturnValueOnce(new Promise<StudentAssignmentPage>((resolve) => (finish = resolve)))
    .mockResolvedValueOnce(page([]));
  render(<AssignedAssessmentsPage />);
  const staleSignal = mocks.list.mock.calls[0][2] as AbortSignal;
  fireEvent.click(screen.getByRole("tab", { name: "Sắp mở" }));
  expect(staleSignal.aborted).toBe(true);
  await act(async () => finish(page([item])));
  expect(screen.getByText("Chưa có bài nào sắp mở")).toBeTruthy();
  expect(screen.queryByText(item.title)).toBeNull();
});

it("keeps the decorative clipboard when the hero file is missing", () => {
  const { container } = render(<AssignedAssessmentsPage />);
  const image = container.querySelector<HTMLImageElement>("header img")!;
  expect(image.getAttribute("src")).toBe("/images/assigned-assessments/hero.webp");
  expect(image.alt).toBe("");
  expect(image.width).toBe(1536);
  expect(image.height).toBe(1024);

  fireEvent.error(image);
  expect(container.querySelector("header img")).toBeNull();
  expect(container.querySelector('header svg[viewBox="0 0 120 80"]')).not.toBeNull();
});
