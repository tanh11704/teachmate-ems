// @vitest-environment jsdom
import { useState } from "react";
import { cleanup, render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ConceptPicker, type SelectedConcept } from "./ConceptPicker";
import type { useConceptOptions } from "./useConceptOptions";

const mocks = vi.hoisted(() => ({ read: vi.fn(), change: vi.fn() }));
vi.mock("./useConceptOptions", () => ({ useConceptOptions: mocks.read }));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const item: SelectedConcept = {
  conceptId: "c1",
  name: "Đạo hàm",
  subjectName: "Toán",
  chapterName: "Giải tích",
  lessonName: "Cực trị",
  source: "WORKSPACE",
  selectable: true,
};
const option = {
  conceptId: "c1",
  name: "Đạo hàm",
  subjectName: "Toán",
  chapterName: "Giải tích",
  lessonName: "Cực trị",
  source: "WORKSPACE" as const,
};
let state: ReturnType<typeof useConceptOptions>;
beforeEach(() => {
  vi.resetAllMocks();
  state = {
    subjects: [
      { id: "math", name: "Toán" },
      { id: "biology", name: "Sinh học" },
    ],
    selectedSubjectId: "math",
    options: [option, { ...option, conceptId: "c2", name: "Tích phân", lessonName: "Diện tích" }],
    loading: false,
    error: null,
    empty: false,
    retry: vi.fn(),
  };
  mocks.read.mockImplementation(() => state);
});
afterEach(cleanup);
function Harness({
  selected = [],
  primary = null,
  maxConcepts,
}: {
  selected?: SelectedConcept[];
  primary?: string | null;
  maxConcepts?: number;
}) {
  const [value, setValue] = useState({ selected, primary });
  return (
    <ConceptPicker
      session={session}
      tenantId="w1"
      selected={value.selected}
      primaryConceptId={value.primary}
      maxConcepts={maxConcepts}
      onChange={(next, main) => {
        mocks.change(next, main);
        setValue({ selected: next, primary: main });
      }}
    />
  );
}
const candidates = () => within(screen.getByRole("list", { name: "Khái niệm có thể chọn" }));
const chosen = () => within(screen.getByRole("list", { name: "Khái niệm đã chọn" }));

it("searches names and lessons without accents and renders paths and source", async () => {
  const user = userEvent.setup();
  render(<Harness selected={[item]} />);
  expect(chosen().getByText("Toán › Giải tích › Cực trị")).toBeTruthy();
  expect(chosen().getByText("Chương trình của tôi")).toBeTruthy();
  const search = screen.getByRole("searchbox", { name: "Tìm bài học hoặc khái niệm" });
  await user.type(search, "DAO HAM");
  expect(candidates().getAllByRole("checkbox")).toHaveLength(1);
  expect(candidates().getByText("Giải tích › Cực trị")).toBeTruthy();
  await user.clear(search);
  await user.type(search, "dien tich");
  expect(candidates().getByRole("checkbox", { name: "Tích phân" })).toBeTruthy();
  await user.type(search, " xyz");
  expect(screen.getByText("Không có kết quả tìm kiếm.")).toBeTruthy();
});
it("selects and removes, sets only one primary and clears it when removed", async () => {
  const user = userEvent.setup();
  render(<Harness />);
  await user.click(candidates().getByRole("checkbox", { name: "Đạo hàm" }));
  await user.click(chosen().getByRole("button", { name: "Đặt làm khái niệm chính: Đạo hàm" }));
  await user.click(candidates().getByRole("checkbox", { name: "Tích phân" }));
  await user.click(chosen().getByRole("button", { name: "Đặt làm khái niệm chính: Tích phân" }));
  expect(chosen().getAllByRole("button", { pressed: true })).toHaveLength(1);
  await user.click(chosen().getByRole("button", { name: "Bỏ khái niệm chính: Tích phân" }));
  expect(mocks.change).toHaveBeenLastCalledWith(expect.any(Array), null);
  await user.click(chosen().getByRole("button", { name: "Đặt làm khái niệm chính: Tích phân" }));
  await user.click(candidates().getByRole("checkbox", { name: "Tích phân" }));
  expect(mocks.change).toHaveBeenLastCalledWith([item], null);
  await user.click(chosen().getByRole("button", { name: "Gỡ Đạo hàm" }));
  expect(mocks.change).toHaveBeenLastCalledWith([], null);
});
it("locks additions at twelve while allowing removal and then another selection", async () => {
  const user = userEvent.setup();
  render(
    <Harness
      selected={Array.from({ length: 12 }, (_, index) => ({
        ...item,
        conceptId: `old-${index}`,
        name: `Mục ${index}`,
      }))}
    />,
  );
  const checkbox = candidates().getByRole("checkbox", { name: "Đạo hàm" });
  expect(checkbox.hasAttribute("disabled")).toBe(true);
  expect(screen.getByText(/Đã chọn tối đa 12/)).toBeTruthy();
  await user.click(checkbox);
  expect(mocks.change).not.toHaveBeenCalled();
  await user.click(chosen().getByRole("button", { name: "Gỡ Mục 0" }));
  expect(checkbox.hasAttribute("disabled")).toBe(false);
  await user.click(checkbox);
  expect(chosen().getAllByRole("listitem")).toHaveLength(12);
});
it("honours a caller-provided limit above twelve", async () => {
  const user = userEvent.setup();
  render(
    <Harness
      maxConcepts={100}
      selected={Array.from({ length: 12 }, (_, index) => ({
        ...item,
        conceptId: `old-${index}`,
        name: `Mục ${index}`,
      }))}
    />,
  );
  await user.click(candidates().getByRole("checkbox", { name: "Đạo hàm" }));
  expect(chosen().getAllByRole("listitem")).toHaveLength(13);
  expect(screen.getByText("Đã chọn (13/100)")).toBeTruthy();
});
it("removes hidden mappings, prevents reselection even with stale options, and handles null labels", async () => {
  const user = userEvent.setup();
  render(
    <Harness
      selected={[
        { ...item, selectable: false },
        {
          ...item,
          conceptId: "missing",
          name: null,
          subjectName: null,
          chapterName: null,
          lessonName: null,
          source: null,
          selectable: false,
        },
      ]}
      primary="c1"
    />,
  );
  expect(chosen().getAllByText(/Đã ẩn/)).toHaveLength(2);
  expect(chosen().getByRole("button", { name: "Gỡ Khái niệm không còn hiển thị" })).toBeTruthy();
  await user.click(chosen().getByRole("button", { name: "Gỡ Đạo hàm" }));
  const hidden = candidates().getByRole("checkbox", { name: /Đạo hàm/ });
  expect(hidden.hasAttribute("disabled")).toBe(true);
  await user.click(hidden);
  expect(mocks.change).toHaveBeenCalledTimes(1);
  expect(mocks.change).toHaveBeenLastCalledWith(
    [expect.objectContaining({ conceptId: "missing" })],
    null,
  );
});
it("switches source and subject without changing controlled selections", async () => {
  const user = userEvent.setup();
  render(<Harness selected={[item]} />);
  await user.selectOptions(screen.getByLabelText("Môn học"), "biology");
  expect(mocks.read).toHaveBeenLastCalledWith(session, "w1", "WORKSPACE", "biology");
  await user.selectOptions(screen.getByLabelText("Nguồn chương trình"), "PLATFORM");
  expect(mocks.read).toHaveBeenLastCalledWith(session, "w1", "PLATFORM", "");
  expect(chosen().getByText("Đạo hàm")).toBeTruthy();
  expect(mocks.change).not.toHaveBeenCalled();
});
it.each(["loading", "subjects", "concepts", "retry", "401", "403"])(
  "renders the %s state",
  async (mode) => {
    if (mode === "loading") state.loading = true;
    if (mode === "subjects") state.subjects = [];
    if (mode === "concepts") state.options = [];
    if (["retry", "401", "403"].includes(mode))
      state.error = { message: "Không thể tải chương trình.", canRetry: mode === "retry" };
    render(<Harness />);
    if (mode === "loading") expect(screen.getByRole("status").textContent).toContain("Đang tải");
    else if (mode === "subjects") {
      const link = screen.getByRole("link", { name: "Chương trình (mở ở tab mới)" });
      expect(link.getAttribute("href")).toBe("/curriculum");
      expect(link.getAttribute("target")).toBe("_blank");
      expect(link.getAttribute("rel")).toBe("noreferrer");
    } else if (mode === "concepts")
      expect(screen.getByText("Môn này chưa có khái niệm.")).toBeTruthy();
    else {
      expect(screen.getByRole("alert").textContent).toContain("Không thể tải");
      if (mode === "retry") {
        await userEvent.setup().click(screen.getByRole("button", { name: "Thử lại" }));
        expect(state.retry).toHaveBeenCalledOnce();
      } else expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull();
    }
  },
);
it("selects with Space and sets primary with Enter using keyboard focus", async () => {
  const user = userEvent.setup();
  render(<Harness />);
  await user.tab();
  await user.tab();
  await user.tab();
  await user.tab();
  expect(document.activeElement).toBe(candidates().getByRole("checkbox", { name: "Đạo hàm" }));
  await user.keyboard(" ");
  await user.tab();
  await user.tab();
  expect(document.activeElement).toBe(
    chosen().getByRole("button", { name: "Đặt làm khái niệm chính: Đạo hàm" }),
  );
  await user.keyboard("{Enter}");
  expect(mocks.change).toHaveBeenLastCalledWith([item], "c1");
});
