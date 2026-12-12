// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { DraftChanges, Release } from "./api";
import { TaxonomyPage } from "./TaxonomyPage";

const mocks = vi.hoisted(() => ({
  listSubjects: vi.fn(),
  listReleases: vi.fn(),
  getChanges: vi.fn(),
  publish: vi.fn(),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  draftApi: () => mocks,
}));

const session: LoginSession = {
  accessToken: "token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "me",
    email: "admin@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "platform",
        workspaceName: "Nền tảng TeachMate",
        workspaceType: "PLATFORM",
        roles: ["SYSTEM_ADMIN"],
        permissions: ["CONTENT_PUBLISH"],
      },
    ],
  },
};
const item = { subjectId: "math", subjectName: "Toán", parentNameBefore: null } as const;
const changes: DraftChanges = {
  baseVersion: 3,
  items: [
    {
      ...item,
      nodeType: "CONCEPT",
      nodeId: "k1",
      change: "ADDED",
      nameBefore: null,
      nameAfter: "Cực trị",
      parentNameAfter: "Tính đơn điệu",
    },
    {
      ...item,
      nodeType: "LESSON",
      nodeId: "b1",
      change: "RENAMED",
      nameBefore: "Bài cũ",
      nameAfter: "Bài mới",
      parentNameAfter: "Chương 1",
    },
  ],
};
const release = (version: number, publishedBy: string, note: string): Release => ({
  id: `release-${version}`,
  version,
  note,
  publishedBy,
  publishedAt: "2026-11-04T01:00:00Z",
});
let container: HTMLDivElement;
let root: Root;

function button(name: string) {
  return [...container.querySelectorAll("button")].find((item) => item.textContent === name)!;
}
async function click(name: string) {
  await act(async () => button(name).click());
}
async function writeNote(value: string) {
  const field = container.querySelector<HTMLTextAreaElement>("#release-note")!;
  const setter = Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype, "value")?.set;
  await act(async () => {
    setter?.call(field, value);
    field.dispatchEvent(new Event("input", { bubbles: true }));
  });
}
async function goToPublish(note: string) {
  await act(async () => root.render(<TaxonomyPage session={session} />));
  await click("Tiếp: Kiểm tra thay đổi");
  await click("Tiếp: Phát hành");
  await writeNote(note);
  await click("Phát hành");
}
function currentStep() {
  return container.querySelector('[aria-current="step"]')?.textContent;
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
  mocks.listSubjects.mockResolvedValue([]);
  mocks.getChanges.mockResolvedValue(changes);
  mocks.listReleases.mockResolvedValue({
    items: [release(3, "someone-else", "Bản trước")],
    hasNext: false,
    totalItems: 1,
  });
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

it("reviews plain-language changes, then publishes once after confirmation", async () => {
  let finish!: (value: Release) => void;
  mocks.publish.mockReturnValue(new Promise((resolve) => (finish = resolve)));
  await act(async () => root.render(<TaxonomyPage session={session} />));
  expect(container.textContent).toContain("Quản trị viên khác");
  expect(container.querySelector("time")?.textContent).toContain("08:00");

  await click("Tiếp: Kiểm tra thay đổi");
  expect(currentStep()).toContain("Kiểm tra thay đổi");
  expect(document.activeElement?.getAttribute("aria-label")).toBe("Các bước phát hành");
  expect(container.textContent).toContain("Thêm 1 kiến thức · Đổi tên 1 bài");
  expect(container.querySelector("summary")?.textContent).toBe("Toán – 2 thay đổi");
  expect(container.textContent).toContain("Đổi tên bài “Bài cũ” thành “Bài mới”");
  expect(container.textContent).not.toContain("k1");

  await click("Tiếp: Phát hành");
  expect(container.querySelector("#publish-title")?.textContent).toBe("Phát hành phiên bản 4");
  await click("Phát hành");
  expect(container.querySelector("#release-note-error")?.textContent).toContain("Hãy viết");
  expect(container.querySelector("dialog")).toBeNull();

  await writeNote("  Bổ sung cực trị ");
  await click("Phát hành");
  expect(container.querySelector("dialog")?.textContent).toContain(
    "Giáo viên sẽ thấy nội dung mới ngay và phiên bản này không sửa được.",
  );
  await click("Phát hành phiên bản 4");
  await act(async () => button("Đang xử lý…")?.click());
  expect(mocks.publish).toHaveBeenCalledTimes(1);
  expect(mocks.publish).toHaveBeenCalledWith("  Bổ sung cực trị ", 3);

  mocks.listReleases.mockResolvedValue({
    items: [release(4, "me", "Bổ sung cực trị")],
    hasNext: false,
    totalItems: 2,
  });
  await act(async () => finish(release(4, "me", "Bổ sung cực trị")));
  expect(container.textContent).toContain("✓ Đã phát hành phiên bản 4");
  expect(container.textContent).toContain("Bạn");
});

it("says there is nothing new and leads back to editing", async () => {
  mocks.getChanges.mockResolvedValue({ baseVersion: 3, items: [] });
  await act(async () => root.render(<TaxonomyPage session={session} />));
  await click("Tiếp: Kiểm tra thay đổi");
  expect(container.textContent).toContain("Chưa có gì mới để phát hành.");
  expect(button("Tiếp: Phát hành")).toBeUndefined();
  await click("Quay lại soạn nội dung");
  expect(currentStep()).toContain("Soạn nội dung");
});

it.each([
  ["another admin published first", "someone-else", "Có người vừa phát hành"],
  ["my earlier request already succeeded", "me", "✓ Đã phát hành phiên bản 4"],
])("handles a stale publish when %s", async (_, publishedBy, text) => {
  mocks.publish.mockRejectedValue(new ApiError(409, { code: "CURRICULUM_TAXONOMY_RELEASE_STALE" }));
  await goToPublish("Bổ sung cực trị");
  mocks.listReleases.mockResolvedValue({
    items: [release(4, publishedBy, "Bổ sung cực trị")],
    hasNext: false,
    totalItems: 2,
  });
  await click("Phát hành phiên bản 4");
  expect(container.textContent).toContain(text);
  if (publishedBy === "me") return;
  expect(currentStep()).toContain("Kiểm tra thay đổi");
  expect(mocks.getChanges).toHaveBeenCalledTimes(2);
});

it("shows a server note error under the note field", async () => {
  mocks.publish.mockRejectedValue(
    new ApiError(422, {
      code: "VALIDATION_FAILED",
      errors: [
        {
          field: "/note",
          code: "CURRICULUM_TAXONOMY_NOTE_INVALID",
          message: "Ghi chú phát hành phải có từ 1 đến 500 ký tự.",
        },
      ],
    }),
  );
  await goToPublish("x");
  await click("Phát hành phiên bản 4");
  expect(container.querySelector("#release-note-error")?.textContent).toBe(
    "Ghi chú phát hành phải có từ 1 đến 500 ký tự.",
  );
  expect(container.querySelector("#release-note-error")?.getAttribute("role")).toBe("alert");
});

it("lists added and removed prerequisite relationships and accepts an edge-only release", async () => {
  const edge = {
    ...item,
    nodeType: "CONCEPT" as const,
    nodeId: "k1",
    nameBefore: null,
    nameAfter: "Cực trị",
    parentNameAfter: null,
  };
  mocks.getChanges.mockResolvedValue({
    baseVersion: 3,
    items: [
      { ...edge, change: "PREREQUISITE_ADDED", relatedNodeId: "k2", relatedName: "Đạo hàm" },
      { ...edge, change: "PREREQUISITE_ADDED", relatedNodeId: "k3", relatedName: "Giới hạn" },
      {
        ...edge,
        change: "PREREQUISITE_REMOVED",
        relatedNodeId: "k4",
        relatedName: "Tính đơn điệu",
        nameBefore: "Cực trị",
        nameAfter: null,
      },
    ],
  });
  await act(async () => root.render(<TaxonomyPage session={session} />));
  await click("Tiếp: Kiểm tra thay đổi");
  expect(container.textContent).toContain("Thêm 2 quan hệ tiên quyết · Bỏ 1 quan hệ tiên quyết");
  expect(container.textContent).toContain("Thêm quan hệ tiên quyết “Đạo hàm” → “Cực trị”");
  expect(container.textContent).toContain("Thêm quan hệ tiên quyết “Giới hạn” → “Cực trị”");
  expect(container.textContent).toContain("Bỏ quan hệ tiên quyết “Tính đơn điệu” → “Cực trị”");
  expect(button("Tiếp: Phát hành").disabled).toBe(false);
});

it("shows a permission denial without retrying the release preview", async () => {
  mocks.getChanges.mockRejectedValue(
    new ApiError(403, { code: "ACCESS_DENIED", detail: "Không có quyền." }),
  );
  await act(async () => root.render(<TaxonomyPage session={session} />));
  await click("Tiếp: Kiểm tra thay đổi");
  expect(container.querySelector('[role="alert"]')?.textContent).toContain(
    "Tài khoản chưa có quyền",
  );
  expect(button("Thử lại")).toBeUndefined();
  expect(button("Tiếp: Phát hành")).toBeUndefined();
});
