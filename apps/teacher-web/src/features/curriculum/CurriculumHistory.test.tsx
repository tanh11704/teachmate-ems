// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { AnimatePresence, MotionGlobalConfig } from "framer-motion";
import type { CurriculumChange, CurriculumChangePage } from "./api";
import { CurriculumHistory } from "./CurriculumHistory";

const mocks = vi.hoisted(() => ({ subject: vi.fn(), concept: vi.fn() }));
vi.mock("./api", () => ({
  curriculumApi: () => ({ listSubjectChanges: mocks.subject, listConceptChanges: mocks.concept }),
}));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const target = { nodeType: "SUBJECT" as const, id: "subject-1", name: "Toán" };
const change: CurriculumChange = {
  id: "change-1",
  nodeType: "CONCEPT",
  nodeId: "concept-1",
  action: "CREATED",
  nameBefore: "A",
  nameAfter: "B",
  parentNameBefore: "Bài 3",
  parentNameAfter: "Bài 4",
  relatedName: "Phân số",
  actorId: "actor-1",
  occurredAt: "2026-11-02T03:00:00Z",
};
const emptyPage: CurriculumChangePage = {
  items: [],
  page: 0,
  size: 20,
  totalItems: 0,
  totalPages: 0,
  hasNext: false,
};
function pageOf(items: CurriculumChange[]): CurriculumChangePage {
  return { ...emptyPage, items, totalItems: items.length, totalPages: items.length ? 1 : 0 };
}
function panel() {
  return render(
    <CurriculumHistory session={session} tenantId="workspace" target={target} onClose={vi.fn()} />,
  );
}
beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
  mocks.subject.mockResolvedValue(emptyPage);
  mocks.concept.mockResolvedValue(emptyPage);
});
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
});

it.each<[CurriculumChange["action"], string]>([
  ["CREATED", "Thêm khái niệm “B” vào “Bài 4”"],
  ["PREREQUISITE_ADDED", "Thêm “Phân số” làm kiến thức cần học trước"],
  ["PREREQUISITE_REMOVED", "Bỏ “Phân số” khỏi kiến thức cần học trước"],
  ["RENAMED", "Đổi tên “A” thành “B”"],
  ["DESCRIPTION_CHANGED", "Sửa mô tả “B”"],
  ["MOVED", "Chuyển “B” từ “Bài 3” sang “Bài 4”"],
  ["REORDERED", "Sắp xếp lại “B”"],
  ["ARCHIVED", "Ẩn “B”"],
  ["RESTORED", "Hiện lại “B”"],
  ["DELETED", "Xóa “A”"],
  ["SUBJECT_UPDATED", "Cập nhật thông tin môn: “A” → “B”"],
])("renders %s as a Vietnamese sentence", async (action, text) => {
  mocks.subject.mockResolvedValue(pageOf([{ ...change, action }]));
  panel();
  expect(await screen.findByText(text)).toBeTruthy();
  expect(screen.queryByText("actor-1")).toBeNull();
});

it.each<[CurriculumChange["nodeType"], string]>([
  ["SUBJECT", "môn"],
  ["CHAPTER", "chương"],
  ["LESSON", "bài học"],
])("uses the %s level label", async (nodeType, label) => {
  mocks.subject.mockResolvedValue(pageOf([{ ...change, nodeType, parentNameAfter: null }]));
  panel();
  expect(await screen.findByText(`Thêm ${label} “B”`)).toBeTruthy();
});

it("describes a subject field update without implying an unchanged name was renamed", async () => {
  mocks.subject.mockResolvedValue(
    pageOf([
      {
        ...change,
        nodeType: "SUBJECT",
        action: "SUBJECT_UPDATED",
        nameBefore: "Toán",
        nameAfter: "Toán",
      },
    ]),
  );
  panel();
  expect(await screen.findByText("Cập nhật thông tin môn “Toán”")).toBeTruthy();
  expect(screen.queryByText(/→/)).toBeNull();
});

it("keeps loaded entries during the exit animation and stops reads and navigation", async () => {
  MotionGlobalConfig.skipAnimations = false;
  mocks.subject.mockResolvedValue({ ...pageOf([change]), hasNext: true, totalPages: 2 });
  const content = (open: boolean) => (
    <AnimatePresence>
      {open && (
        <CurriculumHistory
          session={session}
          tenantId="workspace"
          target={target}
          onClose={vi.fn()}
        />
      )}
    </AnimatePresence>
  );
  const view = render(content(true));
  try {
    await screen.findByText("Thêm khái niệm “B” vào “Bài 4”");
    const signal: AbortSignal = mocks.subject.mock.calls[0][3];
    view.rerender(content(false));
    const exiting = view.container.querySelector('dialog[data-state="closed"]')!;
    expect(exiting).not.toBeNull();
    expect(within(exiting as HTMLElement).getByText("Thêm khái niệm “B” vào “Bài 4”")).toBeTruthy();
    expect(within(exiting as HTMLElement).queryByText("Chưa có thay đổi nào")).toBeNull();
    expect(
      (
        within(exiting as HTMLElement).getByRole("button", {
          name: "Trang sau",
        }) as HTMLButtonElement
      ).disabled,
    ).toBe(true);
    expect(signal.aborted).toBe(true);
    expect(mocks.subject).toHaveBeenCalledTimes(1);
  } finally {
    view.unmount();
    MotionGlobalConfig.skipAnimations = true;
  }
});

it("groups across UTC midnight by the Vietnam date and preserves server order", async () => {
  mocks.subject.mockResolvedValue(
    pageOf([
      { ...change, id: "latest", nameAfter: "Mới", occurredAt: "2026-11-02T16:00:00Z" },
      { ...change, id: "earlier", nameAfter: "Cũ", occurredAt: "2026-11-01T18:00:00Z" },
      { ...change, id: "yesterday", occurredAt: "2026-11-01T16:59:00Z" },
    ]),
  );
  panel();
  const today = await screen.findByRole("region", { name: "Thay đổi ngày 02/11/2026" });
  expect(
    within(today)
      .getAllByRole("listitem")
      .map((item) => item.textContent),
  ).toEqual(["23:00Thêm khái niệm “Mới” vào “Bài 4”", "01:00Thêm khái niệm “Cũ” vào “Bài 4”"]);
  expect(
    within(screen.getByRole("region", { name: "Thay đổi ngày 01/11/2026" })).getByText("23:59"),
  ).toBeTruthy();
});

it("shows loading and empty states with disabled navigation", async () => {
  panel();
  expect(screen.getByRole("status").textContent).toContain("Đang tải");
  expect((screen.getByRole("button", { name: "Trang sau" }) as HTMLButtonElement).disabled).toBe(
    true,
  );
  expect(await screen.findByText("Chưa có thay đổi nào")).toBeTruthy();
  expect((screen.getByRole("button", { name: "Trang trước" }) as HTMLButtonElement).disabled).toBe(
    true,
  );
});

it.each([401, 403, 404, 422, 0])(
  "handles history error %s without showing stale entries",
  async (status) => {
    mocks.subject.mockRejectedValue(new ApiError(status, { detail: "Không thể đọc lịch sử." }));
    panel();
    const alert = await screen.findByRole("alert");
    expect(alert.textContent).toContain(
      status === 401
        ? "đăng nhập lại"
        : status === 403
          ? "không có quyền"
          : "Không thể đọc lịch sử.",
    );
    expect(screen.queryByRole("list")).toBeNull();
    expect(Boolean(screen.queryByRole("button", { name: "Thử lại" }))).toBe(
      status !== 401 && status !== 403,
    );
  },
);

it("retries a failed read on the same page", async () => {
  mocks.subject
    .mockRejectedValueOnce(new ApiError(503, { detail: "Tạm thời chưa thể tải." }))
    .mockResolvedValue(pageOf([change]));
  panel();
  fireEvent.click(await screen.findByRole("button", { name: "Thử lại" }));
  expect(await screen.findByText("Thêm khái niệm “B” vào “Bài 4”")).toBeTruthy();
  expect(mocks.subject).toHaveBeenCalledTimes(2);
  expect(mocks.subject).toHaveBeenLastCalledWith(target.id, 0, 20, expect.any(AbortSignal));
});

it("loads next and previous pages with server pagination", async () => {
  const first = { ...pageOf([change]), totalPages: 2, totalItems: 21, hasNext: true };
  mocks.subject
    .mockResolvedValueOnce(first)
    .mockResolvedValueOnce({
      ...first,
      page: 1,
      hasNext: false,
      items: [{ ...change, action: "ARCHIVED" }],
    })
    .mockResolvedValue(first);
  panel();
  await screen.findByText("Thêm khái niệm “B” vào “Bài 4”");
  fireEvent.click(screen.getByRole("button", { name: "Trang sau" }));
  expect(await screen.findByText("Ẩn “B”")).toBeTruthy();
  expect(screen.getByText("Trang 2 / 2")).toBeTruthy();
  expect((screen.getByRole("button", { name: "Trang sau" }) as HTMLButtonElement).disabled).toBe(
    true,
  );
  fireEvent.click(screen.getByRole("button", { name: "Trang trước" }));
  expect(await screen.findByText("Thêm khái niệm “B” vào “Bài 4”")).toBeTruthy();
  expect(mocks.subject.mock.calls.map((call) => call[1])).toEqual([0, 1, 0]);
});

it("disables pagination while loading and renders stored names as text", async () => {
  const storedName = '<img src=x onerror="alert(1)">';
  mocks.subject
    .mockResolvedValueOnce({
      ...pageOf([{ ...change, nameAfter: storedName }]),
      hasNext: true,
      totalPages: 2,
    })
    .mockReturnValue(new Promise(() => undefined));
  panel();
  expect(await screen.findByText(`Thêm khái niệm “${storedName}” vào “Bài 4”`)).toBeTruthy();
  expect(document.querySelector("img")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Trang sau" }));
  for (const label of ["Trang trước", "Trang sau"]) {
    const button = screen.getByRole("button", { name: label }) as HTMLButtonElement;
    expect(button.disabled).toBe(true);
    fireEvent.click(button);
  }
  expect(mocks.subject).toHaveBeenCalledTimes(2);
});

it("aborts reads on Escape closure while restoring keyboard focus", async () => {
  mocks.subject.mockReturnValue(new Promise(() => undefined));
  const trigger = document.createElement("button");
  document.body.append(trigger);
  trigger.focus();
  const close = vi.fn();
  function Host({ open }: { open: boolean }) {
    return (
      <AnimatePresence>
        {open && (
          <CurriculumHistory
            session={session}
            tenantId="workspace"
            target={target}
            onClose={close}
          />
        )}
      </AnimatePresence>
    );
  }
  const view = render(<Host open />);
  const signal: AbortSignal = mocks.subject.mock.calls[0][3];
  fireEvent(screen.getByRole("dialog"), new Event("cancel", { cancelable: true }));
  expect(close).toHaveBeenCalledOnce();
  view.rerender(<Host open={false} />);
  expect(signal.aborted).toBe(true);
  await waitFor(() => expect(document.activeElement).toBe(trigger));
  trigger.remove();
});
