// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { Subject } from "./api";
import { CurriculumPage } from "./CurriculumPage";

const mocks = vi.hoisted(() => ({
  listSubjects: vi.fn(),
  createSubject: vi.fn(),
  listPlatformSubjects: vi.fn(),
  session: null as LoginSession | null,
}));
vi.mock("@teachmate/auth/react", async (original) => ({
  ...(await original<typeof import("@teachmate/auth/react")>()),
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({
    activeWorkspace: { workspaceId: "workspace", workspaceName: "Cá nhân" },
  }),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  curriculumApi: () => ({
    listSubjects: mocks.listSubjects,
    createSubject: mocks.createSubject,
    listPlatformSubjects: mocks.listPlatformSubjects,
  }),
}));

const subject: Subject = {
  id: "subject-1",
  workspaceId: "workspace",
  name: "Toán",
  gradeLevel: "Lớp 10",
  framework: "GDPT 2018",
  status: "ACTIVE",
  createdAt: "2026-10-18T00:00:00Z",
  updatedAt: "2026-10-18T00:00:00Z",
};
let container: HTMLDivElement;
let root: Root;

function signIn(permissions: string[]) {
  mocks.session = {
    accessToken: "test",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "teacher",
      email: "teacher@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "workspace",
          workspaceName: "Cá nhân",
          workspaceType: "PERSONAL",
          roles: ["TEACHER"],
          permissions,
        },
      ],
    },
  };
}

async function render() {
  await act(async () => root.render(<CurriculumPage />));
}

function type(input: HTMLInputElement, value: string) {
  const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value")?.set;
  setter?.call(input, value);
  input.dispatchEvent(new Event("input", { bubbles: true }));
}

beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.listSubjects.mockResolvedValue([subject]);
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

it("lists active subjects and searches with the chosen filters", async () => {
  signIn(["CONTENT_READ", "CONTENT_AUTHOR"]);
  await render();

  expect(mocks.listSubjects).toHaveBeenCalledWith({ status: "ACTIVE" });
  expect(container.textContent).toContain("Lớp 10 · GDPT 2018");

  const panel = container.querySelector<HTMLDetailsElement>("details")!;
  const toggle = panel.querySelector("summary")!;
  expect(panel.open).toBe(false);
  await act(async () => toggle.click());
  expect(panel.open).toBe(true);

  const searchForm = container.querySelector<HTMLFormElement>('form[aria-label="Tìm môn học"]');
  type(container.querySelector<HTMLInputElement>('input[name="q"]')!, " toán ");
  await act(async () => searchForm?.requestSubmit());

  expect(mocks.listSubjects).toHaveBeenLastCalledWith({
    q: "toán",
    gradeLevel: "",
    status: "ACTIVE",
  });

  await act(async () => toggle.click());
  expect(panel.open).toBe(false);
  await act(async () => toggle.click());
  expect(container.querySelector<HTMLInputElement>('input[name="q"]')!.value).toBe(" toán ");

  type(container.querySelector<HTMLInputElement>('input[name="gradeLevel"]')!, "Lớp 10");
  const status = container.querySelector<HTMLSelectElement>('select[name="status"]')!;
  status.value = "ARCHIVED";
  await act(async () => searchForm!.requestSubmit());

  expect(mocks.listSubjects).toHaveBeenLastCalledWith({
    q: "toán",
    gradeLevel: "Lớp 10",
    status: "ARCHIVED",
  });

  await act(async () =>
    searchForm!.querySelector<HTMLButtonElement>('button[type="reset"]')!.click(),
  );
  expect(container.querySelector<HTMLInputElement>('input[name="q"]')!.value).toBe("");
  expect(container.querySelector<HTMLInputElement>('input[name="gradeLevel"]')!.value).toBe("");
  expect(status.value).toBe("ACTIVE");
  expect(mocks.listSubjects).toHaveBeenLastCalledWith({ status: "ACTIVE" });
});

it("opens the create form on demand and preserves its draft when collapsed", async () => {
  signIn(["CONTENT_READ", "CONTENT_AUTHOR"]);
  await render();
  const toggle = container.querySelector<HTMLButtonElement>(
    '[aria-controls="create-subject-panel"]',
  )!;
  const panel = container.querySelector<HTMLElement>("#create-subject-panel")!;
  expect(panel.hidden).toBe(true);
  expect(toggle.getAttribute("aria-expanded")).toBe("false");
  await act(async () => toggle.click());
  expect(panel.hidden).toBe(false);
  expect(toggle.getAttribute("aria-expanded")).toBe("true");
  type(container.querySelector<HTMLInputElement>("#create-subject-name")!, "Vật lý");
  await act(async () => toggle.click());
  expect(panel.hidden).toBe(true);
  await act(async () => toggle.click());
  expect(container.querySelector<HTMLInputElement>("#create-subject-name")!.value).toBe("Vật lý");
});

it("shows the server field error under the subject name", async () => {
  signIn(["CONTENT_READ", "CONTENT_AUTHOR"]);
  mocks.createSubject.mockRejectedValue(
    new ApiError(422, {
      code: "VALIDATION_FAILED",
      detail: "Dữ liệu chưa hợp lệ.",
      errors: [
        { field: "/name", code: "CURRICULUM_NAME_INVALID", message: "Tên môn không hợp lệ." },
      ],
    }),
  );
  await render();

  await act(async () =>
    container.querySelector<HTMLButtonElement>('[aria-controls="create-subject-panel"]')!.click(),
  );
  const createForm = container.querySelector<HTMLFormElement>('form[aria-label="Tạo môn học"]');
  type(container.querySelector<HTMLInputElement>("#create-subject-name")!, "Toán");
  type(container.querySelector<HTMLInputElement>("#create-subject-gradeLevel")!, "Lớp 10");
  await act(async () => createForm?.requestSubmit());

  expect(mocks.createSubject).toHaveBeenCalledWith({
    name: "Toán",
    gradeLevel: "Lớp 10",
    framework: "",
  });
  expect(container.querySelector("#create-subject-name")?.getAttribute("aria-invalid")).toBe(
    "true",
  );
  expect(container.querySelector("#create-subject-name-error")?.textContent).toBe(
    "Tên môn không hợp lệ.",
  );
});

it("keeps readers in view-only mode", async () => {
  signIn(["CONTENT_READ"]);
  await render();

  expect(container.textContent).toContain("Bạn không có quyền soạn chương trình");
  expect(container.querySelector('form[aria-label="Tạo môn học"]')).toBeNull();
  const panel = container.querySelector("#curriculum-panel-mine")!;
  expect([...panel.querySelectorAll("button")].map((button) => button.textContent)).toEqual([
    "Tìm kiếm",
    "Áp dụng bộ lọc",
    "Xóa bộ lọc",
    "Xem chương trình",
  ]);
});

it("switches between own and standard curriculum by keyboard without losing a draft", async () => {
  signIn(["CONTENT_READ", "CONTENT_AUTHOR"]);
  mocks.listPlatformSubjects.mockResolvedValue([]);
  await render();
  const tabs = [...container.querySelectorAll<HTMLButtonElement>('[role="tab"]')];
  const mine = container.querySelector<HTMLElement>("#curriculum-panel-mine")!;
  expect(tabs.map((tab) => tab.textContent)).toEqual([
    "Chương trình của tôi",
    "Chương trình chuẩn",
  ]);
  expect(mocks.listPlatformSubjects).not.toHaveBeenCalled();
  type(container.querySelector<HTMLInputElement>("#create-subject-name")!, "Vật lý");

  await act(async () =>
    tabs[0].dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowRight", bubbles: true })),
  );
  expect(tabs[1].getAttribute("aria-selected")).toBe("true");
  expect(document.activeElement).toBe(tabs[1]);
  expect(mine.hidden).toBe(true);
  expect(mocks.listPlatformSubjects).toHaveBeenCalledTimes(1);
  expect(container.textContent).toContain("Chương trình chuẩn đang được chuẩn bị.");

  const openOwn = [...container.querySelectorAll("button")].find(
    (button) => button.textContent === "Mở “Chương trình của tôi”",
  )!;
  await act(async () => openOwn.click());
  expect(tabs[0].getAttribute("aria-selected")).toBe("true");
  expect(document.activeElement).toBe(tabs[0]);
  expect(mine.hidden).toBe(false);
  expect(container.querySelector<HTMLInputElement>("#create-subject-name")!.value).toBe("Vật lý");
});
