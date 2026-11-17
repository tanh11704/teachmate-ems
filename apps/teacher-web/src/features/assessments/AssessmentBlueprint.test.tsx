// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { Assessment, AssessmentBlueprint as Blueprint, BlueprintGeneration } from "./api";
import { AssessmentBlueprint } from "./AssessmentBlueprint";
const mocks = vi.hoisted(() => ({
  session: null as LoginSession | null,
  workspaceId: "workspace-a",
  blueprint: vi.fn(),
  save: vi.fn(),
  generate: vi.fn(),
  items: vi.fn(),
  options: vi.fn(),
}));
vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  assessmentApi: () => ({
    blueprint: mocks.blueprint,
    saveBlueprint: mocks.save,
    generate: mocks.generate,
    items: mocks.items,
  }),
}));
vi.mock("../questions/useConceptOptions", () => ({ useConceptOptions: mocks.options }));
const concept = {
  conceptId: "concept-a",
  name: "Đạo hàm",
  subjectName: "Toán",
  chapterName: "Giải tích",
  lessonName: "Cực trị",
  source: "WORKSPACE",
};
const empty: Blueprint = {
  assessmentId: "assessment-a",
  blueprintVersion: 0,
  itemsVersion: 0,
  pointsPerItem: 1,
  totalQuestionCount: 0,
  cells: [],
  latestGeneration: null,
};
const saved: Blueprint = {
  ...empty,
  blueprintVersion: 1,
  totalQuestionCount: 2,
  cells: [
    {
      position: 1,
      conceptId: "concept-a",
      concept,
      cognitiveLevel: "VAN_DUNG",
      questionCount: 2,
      availableCount: 2,
    },
  ],
};
const applied: BlueprintGeneration = {
  id: "run-a",
  blueprintVersion: 1,
  seed: 42,
  seedSource: "CLIENT",
  algorithm: "SEEDED_SHUFFLE_V1",
  status: "APPLIED",
  requestedCount: 2,
  selectedCount: 2,
  shortfall: 0,
  candidateFingerprint: "a".repeat(64),
  baseItemsVersion: 0,
  resultItemsVersion: 1,
  generatedBy: "teacher",
  generatedAt: "2026-11-13T01:00:00Z",
  cells: [
    {
      position: 1,
      conceptId: "concept-a",
      concept,
      cognitiveLevel: "VAN_DUNG",
      requested: 2,
      available: 2,
      selected: 2,
      shortfall: 0,
    },
  ],
  items: [],
};
let container: HTMLDivElement, root: Root;
const onApplied = vi.fn();
function permissions(values: string[]) {
  mocks.session = {
    accessToken: "test-token",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "teacher",
      email: "teacher@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: mocks.workspaceId,
          workspaceName: "Test",
          workspaceType: "ORGANIZATION",
          roles: ["TEACHER"],
          permissions: values,
        },
      ],
    },
  };
}
async function render(status: "DRAFT" | "PUBLISHED" = "DRAFT", draftItemCount?: number) {
  await act(async () =>
    root.render(
      <AssessmentBlueprint
        assessment={{ id: "assessment-a", status } as Assessment}
        draftItemCount={draftItemCount}
        onApplied={onApplied}
      />,
    ),
  );
}
function button(text: string) {
  return Array.from(container.querySelectorAll("button")).find(
    (button) => button.textContent === text,
  )!;
}
function labelled(label: string) {
  return container.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)!;
}
function matrixCells() {
  return container.querySelectorAll('[aria-label="Các ô ma trận"] [data-cell]');
}
async function click(text: string) {
  expect(button(text)).toBeDefined();
  await act(async () => button(text).click());
}
async function input(label: string, value: string) {
  const labelNode = Array.from(container.querySelectorAll("label")).find(
    (node) => node.firstChild?.textContent === label,
  )!;
  const element = (labelNode?.querySelector("input,select") ??
    (labelNode?.htmlFor ? document.getElementById(labelNode.htmlFor) : null)) as
    HTMLInputElement | HTMLSelectElement;
  expect(element).toBeTruthy();
  await act(async () => {
    const prototype =
      element.tagName === "SELECT" ? HTMLSelectElement.prototype : HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(prototype, "value")!.set!.call(element, value);
    element.dispatchEvent(
      new Event(element.tagName === "SELECT" ? "change" : "input", { bubbles: true }),
    );
  });
}
beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.workspaceId = "workspace-a";
  permissions(["ASSESSMENT_MANAGE", "CONTENT_READ"]);
  mocks.blueprint.mockResolvedValue(empty);
  mocks.items.mockResolvedValue({ itemsVersion: 0, itemCount: 0 });
  mocks.generate.mockResolvedValue(applied);
  mocks.save.mockResolvedValue(saved);
  mocks.options.mockReturnValue({
    subjects: [{ id: "math", name: "Toán" }],
    selectedSubjectId: "math",
    options: [concept],
    loading: false,
    error: null,
  });
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
  Object.defineProperty(HTMLDialogElement.prototype, "showModal", {
    configurable: true,
    value: vi.fn(function (this: HTMLDialogElement) {
      this.open = true;
    }),
  });
  Object.defineProperty(HTMLDialogElement.prototype, "close", {
    configurable: true,
    value: vi.fn(function (this: HTMLDialogElement) {
      this.open = false;
    }),
  });
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});
describe("assessment blueprint", () => {
  it("shows loading then empty and adds/removes cells with duplicate validation", async () => {
    let resolve!: (value: Blueprint) => void;
    mocks.blueprint.mockReturnValue(
      new Promise<Blueprint>((r) => {
        resolve = r;
      }),
    );
    await render();
    expect(container.textContent).toContain("Đang tải ma trận");
    await act(async () => resolve(empty));
    expect(container.textContent).toContain("Chưa có ma trận");
    await input("Khái niệm", "concept-a");
    await click("Thêm vào ma trận");
    expect(matrixCells()).toHaveLength(1);
    await click("Thêm vào ma trận");
    expect(container.textContent).toContain("đã có trong ma trận");
    await act(async () => labelled("Gỡ Đạo hàm – Nhận biết").click());
    expect(matrixCells()).toHaveLength(0);
  });
  it("saves expected version and displays conflict reload action", async () => {
    await render();
    await input("Khái niệm", "concept-a");
    await click("Thêm vào ma trận");
    mocks.save.mockRejectedValue(
      new ApiError(409, {
        detail: "Ma trận đã thay đổi",
        code: "ASSESSMENT_BLUEPRINT_VERSION_CONFLICT",
      }),
    );
    await click("Lưu ma trận");
    expect(mocks.save).toHaveBeenCalledWith("assessment-a", 0, 1, [
      { conceptId: "concept-a", cognitiveLevel: "NHAN_BIET", questionCount: 1 },
    ]);
    expect(button("Tải lại ma trận")).toBeTruthy();
  });
  it("applies generation, reports coverage and calls parent", async () => {
    mocks.blueprint.mockResolvedValue(saved);
    await render();
    await input("Seed (tùy chọn)", "42");
    await click("Sinh đề");
    expect(onApplied).toHaveBeenCalledOnce();
    expect(container.textContent).toContain("Đủ độ phủ — đã cập nhật danh sách câu");
    expect(container.textContent).toContain("Seed: 42");
    const bar = container.querySelector(
      '[aria-label="Độ phủ theo khái niệm và mức độ"] [role="progressbar"]',
    );
    expect(bar?.getAttribute("aria-valuenow")).toBe("2");
    expect(bar?.getAttribute("aria-valuemax")).toBe("2");
  });
  it("reports incomplete shortfall without calling onApplied", async () => {
    mocks.blueprint.mockResolvedValue(saved);
    mocks.generate.mockResolvedValue({
      ...applied,
      status: "INCOMPLETE",
      selectedCount: 0,
      shortfall: 2,
      resultItemsVersion: null,
      cells: [{ ...applied.cells[0], available: 0, selected: 0, shortfall: 2 }],
    });
    await render();
    await click("Sinh đề");
    expect(onApplied).not.toHaveBeenCalled();
    expect(container.textContent).toContain("danh sách câu chưa thay đổi");
    expect(container.textContent).not.toContain("Danh sách câu đã được chỉnh sau lần sinh này");
    expect(container.querySelector('[role="alert"]')?.textContent).toContain(
      "Thiếu 2 câu Vận dụng — Đạo hàm",
    );
    expect(container.querySelector(".coverage-count")?.className).toBe(
      "coverage-count blueprint-short",
    );
    expect(container.querySelector(".coverage-bar > span")?.className).toBe("is-short");
  });
  it("reuses generation id after network error and replaces it after success", async () => {
    mocks.blueprint.mockResolvedValue(saved);
    mocks.generate.mockRejectedValueOnce(new TypeError("Mất mạng")).mockResolvedValue(applied);
    await render();
    await click("Sinh đề");
    await click("Sinh đề");
    expect(mocks.generate.mock.calls[0]).toEqual(mocks.generate.mock.calls[1]);
    await click("Sinh đề");
    await act(async () =>
      Array.from(container.querySelectorAll<HTMLButtonElement>("dialog button"))
        .find((button) => button.textContent === "Sinh đề")
        ?.click(),
    ); // confirm replacing the applied list
    const calls = mocks.generate.mock.calls;
    expect(calls[2][1]).not.toEqual(calls[1][1]);
  });
  it("keeps both id and original payload after a late items refresh on a network retry", async () => {
    mocks.blueprint.mockResolvedValue(saved);
    let resolveItems!: (value: { itemsVersion: number; itemCount: number }) => void;
    mocks.items.mockReturnValue(
      new Promise((resolve) => {
        resolveItems = resolve;
      }),
    );
    mocks.generate.mockRejectedValueOnce(new TypeError("Mất mạng")).mockResolvedValue(applied);
    await render();
    await click("Sinh đề");
    await act(async () => resolveItems({ itemsVersion: 9, itemCount: 0 }));
    await click("Sinh đề");
    await act(async () =>
      Array.from(container.querySelectorAll<HTMLButtonElement>("dialog button"))
        .find((button) => button.textContent === "Sinh đề")
        ?.click(),
    );
    expect(mocks.generate.mock.calls[1]).toEqual(mocks.generate.mock.calls[0]);
  });
  it("rotates the generation id after a policy error or a seed edit", async () => {
    mocks.blueprint.mockResolvedValue(saved);
    mocks.generate
      .mockRejectedValueOnce(new ApiError(422, { detail: "Không đủ quyền dùng câu hỏi" }))
      .mockRejectedValueOnce(new TypeError("Mất mạng"))
      .mockResolvedValue(applied);
    await render();
    await click("Sinh đề");
    await click("Sinh đề");
    expect(mocks.generate.mock.calls[0][1]).not.toEqual(mocks.generate.mock.calls[1][1]);
    await input("Seed (tùy chọn)", "77");
    await click("Sinh đề");
    expect(mocks.generate.mock.calls[2][1]).not.toEqual(mocks.generate.mock.calls[1][1]);
    expect(mocks.generate.mock.calls[2][2].seed).toBe(77);
  });
  it("marks a pending save busy and blocks generation while dirty", async () => {
    let resolve!: (value: Blueprint) => void;
    mocks.save.mockReturnValue(
      new Promise<Blueprint>((r) => {
        resolve = r;
      }),
    );
    await render();
    await input("Khái niệm", "concept-a");
    await click("Thêm vào ma trận");
    expect(button("Sinh đề").disabled).toBe(true);
    expect(container.textContent).toContain("Lưu ma trận trước khi sinh đề");
    await click("Lưu ma trận");
    expect(button("Đang lưu…").getAttribute("aria-busy")).toBe("true");
    await act(async () => resolve(saved));
  });
  it("reviewer and published views are read-only while retaining coverage", async () => {
    mocks.blueprint.mockResolvedValue({ ...saved, latestGeneration: applied });
    permissions(["ASSESSMENT_REVIEW"]);
    await render();
    expect(container.querySelector("input,select")).toBeNull();
    expect(button("Sinh đề")).toBeUndefined();
    expect(container.textContent).toContain("Độ phủ lần sinh gần nhất");
    permissions(["ASSESSMENT_MANAGE", "CONTENT_READ"]);
    await render("PUBLISHED");
    expect(container.querySelector("input,select")).not.toBeNull();
  });
  it("blocks generate without CONTENT_READ", async () => {
    permissions(["ASSESSMENT_MANAGE"]);
    mocks.blueprint.mockResolvedValue(saved);
    await render();
    expect(button("Sinh đề").disabled).toBe(true);
    expect(container.textContent).toContain("Bạn cần quyền xem ngân hàng");
  });
  it("confirms replacement when items exist and shows pending label", async () => {
    mocks.blueprint.mockResolvedValue({ ...saved, itemsVersion: 3 });
    mocks.items.mockResolvedValue({ itemsVersion: 3, itemCount: 4 });
    let resolve!: (value: BlueprintGeneration) => void;
    mocks.generate.mockReturnValue(
      new Promise<BlueprintGeneration>((r) => {
        resolve = r;
      }),
    );
    await render();
    await click("Sinh đề");
    expect(container.querySelector("dialog")?.textContent).toContain("thay toàn bộ 4 câu");
    expect(mocks.generate).not.toHaveBeenCalled();
    await act(async () =>
      Array.from(container.querySelectorAll<HTMLButtonElement>("dialog button"))
        .find((button) => button.textContent === "Sinh đề")
        ?.click(),
    );
    expect(button("Đang sinh đề…").getAttribute("aria-busy")).toBe("true");
    await act(async () => resolve(applied));
  });
  it("confirms before discarding unsaved composer items on a new draft", async () => {
    mocks.blueprint.mockResolvedValue(saved);
    await render("DRAFT", 3);
    await click("Sinh đề");
    expect(container.querySelector("dialog")?.textContent).toContain("thay toàn bộ 3 câu");
    expect(mocks.generate).not.toHaveBeenCalled();
  });
  it("adds a level from the matrix grid and keeps cells in grid order", async () => {
    mocks.blueprint.mockResolvedValue(saved);
    await render();
    await act(async () => labelled("Thêm Đạo hàm – Nhận biết").click());
    expect(matrixCells()).toHaveLength(2);
    await click("Lưu ma trận");
    expect(mocks.save).toHaveBeenCalledWith("assessment-a", 1, 1, [
      { conceptId: "concept-a", cognitiveLevel: "NHAN_BIET", questionCount: 1 },
      { conceptId: "concept-a", cognitiveLevel: "VAN_DUNG", questionCount: 2 },
    ]);
  });
  it("marks cells the bank cannot fill and explains it in a tooltip", async () => {
    mocks.blueprint.mockResolvedValue({
      ...saved,
      cells: [{ ...saved.cells[0], availableCount: 1 }],
    });
    await render();
    expect(matrixCells()[0].classList.contains("is-short")).toBe(true);
    const trigger = labelled("Giải thích số câu có sẵn");
    const tip = document.getElementById(trigger.getAttribute("aria-describedby")!)!;
    expect(tip.hasAttribute("data-open")).toBe(false);
    await act(async () => trigger.focus());
    expect(tip.hasAttribute("data-open")).toBe(true);
    expect(tip.textContent).toContain("chưa đủ số câu yêu cầu");
  });
  it("drops a late response when workspace changes", async () => {
    let resolve!: (value: Blueprint) => void;
    mocks.blueprint.mockReturnValueOnce(
      new Promise<Blueprint>((r) => {
        resolve = r;
      }),
    );
    await render();
    mocks.workspaceId = "workspace-b";
    permissions(["ASSESSMENT_MANAGE", "CONTENT_READ"]);
    await render();
    await act(async () => resolve({ ...saved, pointsPerItem: 99 }));
    expect(container.textContent).toContain("Chưa có ma trận");
  });
});
