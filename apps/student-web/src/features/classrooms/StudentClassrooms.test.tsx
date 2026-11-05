// @vitest-environment jsdom
import { act, StrictMode } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { StudentClassrooms } from "./StudentClassrooms";
const mocks = vi.hoisted(() => ({
  preview: vi.fn(),
  join: vi.fn(),
  name: vi.fn(),
  reload: vi.fn(),
  session: null as LoginSession | null,
}));
vi.mock("./api", () => ({
  previewClassroom: mocks.preview,
  joinClassroom: mocks.join,
  myInvitations: vi.fn().mockResolvedValue({
    items: [],
    page: 0,
    size: 20,
    totalItems: 0,
    totalPages: 0,
    hasNext: false,
  }),
}));
vi.mock("@teachmate/auth", async (original) => ({
  ...(await original<typeof import("@teachmate/auth")>()),
  updateAccountDisplayName: mocks.name,
}));
vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session: mocks.session, reloadSession: mocks.reload }),
}));
vi.mock("./MyClassrooms", () => ({
  MyClassrooms: ({ highlightClassroomId }: { highlightClassroomId: string }) => (
    <section aria-label="Lớp của tôi">
      <h2>Lớp học của tôi</h2>
      <span>{highlightClassroomId}</span>
    </section>
  ),
}));
let container: HTMLDivElement;
let root: Root;
beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  window.history.replaceState({}, "", "/classrooms");
  sessionStorage.clear();
  mocks.session = {
    accessToken: "test-token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "student",
      email: "student@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "workspace",
          workspaceName: "Cá nhân",
          workspaceType: "PERSONAL",
          roles: ["STUDENT"],
          permissions: ["CLASSROOM_JOIN"],
        },
      ],
    },
  };
  mocks.preview.mockResolvedValue({
    classroomId: "classroom",
    name: "Toán 12A",
    subject: "Toán",
    gradeLevel: "12",
  });
  mocks.join.mockResolvedValue({
    id: "enrollment",
    classroomId: "classroom",
    status: "ACTIVE",
    joinedAt: "2026-10-18T00:00:00Z",
  });
  mocks.name.mockResolvedValue({ displayName: "Minh An" });
  mocks.reload.mockResolvedValue(undefined);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});
async function render() {
  await act(async () =>
    root.render(
      <StrictMode>
        <StudentClassrooms />
      </StrictMode>,
    ),
  );
}
async function submit(index: number) {
  await act(async () => {
    const form = container.querySelectorAll("form").item(index);
    form.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
  });
}
async function type(selector: string, value: string) {
  await act(async () => {
    const input = container.querySelector<HTMLInputElement>(selector)!;
    Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")!.set!.call(input, value);
    input.dispatchEvent(new Event("input", { bubbles: true }));
  });
}
it("puts invitation first and automatically previews once under StrictMode without joining", async () => {
  window.history.replaceState({}, "", "/classrooms?code=abcd2345");
  await render();
  expect(mocks.preview).toHaveBeenCalledOnce();
  expect(mocks.preview.mock.calls[0][3]).toBe("ABCD2345");
  expect(container.textContent!.indexOf("Tham gia lớp học")).toBeLessThan(
    container.textContent!.indexOf("Lớp học của tôi"),
  );
  expect(container.textContent).toContain("Toán 12A");
  expect(container.querySelectorAll("h1")).toHaveLength(1);
  expect(mocks.join).not.toHaveBeenCalled();
});
it("shows own classes first without a code, accepts a pasted invitation and normalizes its code", async () => {
  await render();
  expect(container.textContent!.indexOf("Lớp học của tôi")).toBeLessThan(
    container.textContent!.indexOf("Tham gia lớp học"),
  );
  expect(mocks.preview).not.toHaveBeenCalled();
  await type("#join-code", "https://student.example.test/classrooms?code=abcd2345");
  await submit(0);
  expect(mocks.preview.mock.calls[0][3]).toBe("ABCD2345");
  const input = container.querySelector<HTMLInputElement>("#join-code")!;
  expect(input.value).toBe("ABCD2345");
  expect(input.autocomplete).toBe("off");
  expect(input.inputMode).toBe("text");
});
it("joins first, then saves the optional name in the same confirmation and highlights the class", async () => {
  window.history.replaceState({}, "", "/classrooms?code=ABCD2345");
  await render();
  const name = container.querySelector<HTMLInputElement>("#join-name")!;
  expect(name.required).toBe(false);
  await type("#join-name", "Minh An");
  await submit(1);
  expect(mocks.name).toHaveBeenCalledOnce();
  expect(mocks.join.mock.invocationCallOrder[0]).toBeLessThan(
    mocks.name.mock.invocationCallOrder[0],
  );
  expect(container.querySelector('[role="status"]')?.textContent).toContain(
    "Bạn đã vào lớp Toán 12A",
  );
  expect(container.querySelector('[aria-label="Lớp của tôi"]')?.textContent).toContain("classroom");
});
it("allows a nameless student to join without adding a mandatory name gate", async () => {
  window.history.replaceState({}, "", "/classrooms?code=ABCD2345");
  await render();
  await submit(1);
  expect(mocks.name).not.toHaveBeenCalled();
  expect(mocks.join).toHaveBeenCalledOnce();
});
it("shows an existing name compactly and lets the student edit it", async () => {
  mocks.session!.user.displayName = "Minh An";
  window.history.replaceState({}, "", "/classrooms?code=ABCD2345");
  await render();
  expect(container.querySelector("#join-name")).toBeNull();
  expect(container.textContent).toContain("Tên trong lớp: Minh An");
  await act(async () =>
    Array.from(container.querySelectorAll("button"))
      .find((button) => button.textContent === "Sửa")!
      .click(),
  );
  expect(container.querySelector<HTMLInputElement>("#join-name")!.value).toBe("Minh An");
});
it("keeps the student in the class when saving the name fails and lets them retry", async () => {
  window.history.replaceState({}, "", "/classrooms?code=ABCD2345");
  await render();
  mocks.name.mockRejectedValueOnce(new Error("Không thể lưu tên."));
  await type("#join-name", "Minh An");
  await submit(1);
  expect(mocks.join).toHaveBeenCalledOnce();
  expect(container.textContent).toContain("Bạn đã vào lớp Toán 12A");
  expect(container.querySelector('[role="alert"]')).toBeNull();
  expect(container.querySelector("#name-warning")?.textContent).toContain(
    "chưa lưu được tên hiển thị: Không thể lưu tên.",
  );
  expect(container.querySelector<HTMLInputElement>("#retry-name")!.value).toBe("Minh An");
  await submit(1);
  expect(mocks.name).toHaveBeenCalledTimes(2);
  expect(mocks.join).toHaveBeenCalledOnce();
  expect(container.querySelector("#name-warning")).toBeNull();
});
it("does not change the profile name when joining fails", async () => {
  window.history.replaceState({}, "", "/classrooms?code=ABCD2345");
  await render();
  mocks.join.mockRejectedValueOnce(new Error("Lớp học đã đủ số lượng học sinh."));
  await type("#join-name", "Minh An");
  await submit(1);
  expect(mocks.name).not.toHaveBeenCalled();
  expect(container.querySelector('[role="alert"]')?.className).toContain("text-danger");
});
it("renders the join form and class list as distinct siblings without React key warnings", async () => {
  const errors = vi.spyOn(console, "error").mockImplementation(() => undefined);
  await render();
  expect(errors.mock.calls.flat().join(" ")).not.toContain("same key");
  errors.mockRestore();
});
it("removes the consumed invitation code from the address bar", async () => {
  window.history.replaceState({}, "", "/classrooms?code=ABCD2345&tab=x");
  await render();
  expect(window.location.search).toBe("?tab=x");
  expect(mocks.preview.mock.calls[0][3]).toBe("ABCD2345");
});
it("marks the code field invalid only for code errors, not for a full class", async () => {
  mocks.preview.mockRejectedValueOnce(
    new ApiError(409, { code: "CLASSROOM_FULL", detail: "Lớp học đã đủ số lượng học sinh." }),
  );
  window.history.replaceState({}, "", "/classrooms?code=ABCD2345");
  await render();
  const input = () => container.querySelector("#join-code")!;
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("đủ số lượng");
  expect(input().getAttribute("aria-invalid")).toBe("false");
  expect(input().className).not.toContain("border-danger");
  mocks.preview.mockRejectedValueOnce(
    new ApiError(404, { code: "CLASSROOM_JOIN_CODE_INVALID", detail: "Mã không hợp lệ." }),
  );
  await submit(0);
  expect(input().getAttribute("aria-invalid")).toBe("true");
  expect(input().getAttribute("aria-describedby")).toContain("join-error");
});
