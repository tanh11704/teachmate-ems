// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { packAuthorWorkspace, type PackDraft } from "./api";
import { QuestionPacksPage } from "./QuestionPacksPage";

const mocks = vi.hoisted(() => ({
  drafts: vi.fn(),
  candidates: vi.fn(),
  draft: vi.fn(),
  create: vi.fn(),
  update: vi.fn(),
  cover: vi.fn(),
  upload: vi.fn(),
}));

vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  questionPackApi: () => mocks,
}));

const draft: PackDraft = {
  id: "pack",
  title: "Gói Toán",
  subject: "Toán",
  coverage: "Đạo hàm",
  terms: "Dùng trong lớp",
  coverMediaId: "cover",
  status: "DRAFT",
  draftRevision: 1,
  items: [
    {
      questionId: "question",
      version: 3,
      excerpt: "Tính đạo hàm.",
      provenance: { source: "Giáo trình", sourceDocument: null },
      declaration: {
        rightsBasis: "PLATFORM_AUTHORED",
        evidenceReference: "REF-1",
        declaredBy: "editor",
        declaredAt: "2026-12-04T00:00:00Z",
        status: "DECLARED",
      },
    },
  ],
};

let container: HTMLDivElement;
let root: Root;

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.drafts.mockResolvedValue({
    items: [
      {
        id: draft.id,
        title: draft.title,
        subject: draft.subject,
        questionCount: 1,
        updatedAt: "2026-12-04T00:00:00Z",
      },
    ],
    hasNext: false,
  });
  mocks.candidates.mockResolvedValue({ items: [], hasNext: false });
  mocks.draft.mockResolvedValue(draft);
  mocks.cover.mockRejectedValue(new ApiError(404, {}));
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});

afterEach(() => {
  act(() => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

const button = (name: string) =>
  [...container.querySelectorAll("button")].find((value) => value.textContent?.includes(name))!;

it("allows only the dedicated permission in a platform workspace for an override-granted editor", () => {
  const session: LoginSession = {
    accessToken: "fixture-token",
    expiresAt: "2026-12-04T00:15:00Z",
    user: {
      id: "editor",
      email: "editor@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "org",
          workspaceName: "Tổ chức",
          workspaceType: "ORGANIZATION",
          roles: ["ORG_MANAGER"],
          permissions: ["QUESTION_PACK_AUTHOR"],
        },
        {
          workspaceId: "platform",
          workspaceName: "Nền tảng",
          workspaceType: "PLATFORM",
          roles: ["TEACHER"],
          permissions: [],
        },
      ],
    },
  };
  expect(packAuthorWorkspace(session)).toBeUndefined();
  session.user.memberships[1].permissions.push("QUESTION_PACK_AUTHOR");
  expect(packAuthorWorkspace(session)).toBe("platform");
});

it("shows permission denial for a revoked workspace permission", async () => {
  mocks.drafts.mockRejectedValue(new ApiError(403, { detail: "Từ chối" }));
  await act(async () =>
    root.render(<QuestionPacksPage token="fixture-token" workspaceId="platform" />),
  );
  expect(container.querySelector('[role="alert"]')?.textContent).toContain("Bạn không có quyền");
  expect(container.textContent).toContain("Không tìm thấy câu hỏi đủ điều kiện");
});

it("recreates the file control when starting another draft", async () => {
  await act(async () =>
    root.render(<QuestionPacksPage token="fixture-token" workspaceId="platform" />),
  );
  const upload = container.querySelector('input[type="file"]');
  expect(upload).not.toBeNull();
  await act(async () => button("Tạo bản nháp").click());
  expect(container.querySelector('input[type="file"]')).not.toBe(upload);
});

it("opens a shared draft, shows declarations as unverified and saves the exact revision", async () => {
  let complete: (value: PackDraft) => void = () => {};
  mocks.update.mockImplementation(
    () =>
      new Promise<PackDraft>((resolve) => {
        complete = resolve;
      }),
  );
  await act(async () =>
    root.render(<QuestionPacksPage token="fixture-token" workspaceId="platform" />),
  );
  await act(async () => button(draft.title).click());
  expect(container.textContent).toContain("Chưa xác minh");
  expect(container.textContent).toContain("Phiên bản 3");
  await act(async () => container.querySelector("form")!.requestSubmit());
  expect(button("Đang lưu bản nháp").disabled).toBe(true);
  expect(mocks.update).toHaveBeenCalledWith(
    "pack",
    1,
    expect.objectContaining({
      items: [
        {
          questionId: "question",
          version: 3,
          rightsBasis: "PLATFORM_AUTHORED",
          evidenceReference: "REF-1",
        },
      ],
    }),
  );
  await act(async () => complete({ ...draft, draftRevision: 2 }));
  expect(container.textContent).toContain("Đã lưu bản nháp");
  expect(container.textContent).toContain("Lần lưu 2");
});
