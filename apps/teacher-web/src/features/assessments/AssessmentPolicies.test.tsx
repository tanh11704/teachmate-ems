// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import type { Assessment } from "./api";
import { AssessmentPolicies } from "./AssessmentPolicies";

const mocks = vi.hoisted(() => ({
  session: null as LoginSession | null,
  workspaceId: "workspace-a",
  list: vi.fn(),
  configure: vi.fn(),
  preview: vi.fn(),
}));
vi.mock("@teachmate/auth/react", async () => ({
  hasPermission: (await import("@teachmate/auth")).hasPermission,
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("./api")>()),
  assessmentApi: () => ({ list: mocks.list, configure: mocks.configure, preview: mocks.preview }),
}));

const assessment: Assessment = {
  id: "assessment-a",
  workspaceId: "workspace-a",
  title: "Đề Toán",
  policySnapshot: {
    assessmentId: "assessment-a",
    workspaceId: "workspace-a",
    version: 3,
    createdBy: "teacher-a",
    createdAt: "2026-10-18T01:00:00Z",
    policy: {
      durationSeconds: 1800,
      maxAttempts: 2,
      feedbackReleaseMode: "MANUAL_RELEASE",
      feedbackDetailLevel: "SCORE_ONLY",
      shuffleQuestions: true,
      shuffleAnswers: false,
      opensAt: "2026-10-18T01:00:00Z",
      closesAt: "2026-10-18T03:00:00Z",
      reconnectGraceSeconds: 60,
    },
  },
};
let container: HTMLDivElement;
let root: Root;
function sessionWith(permissions: string[], workspaceId = "workspace-a"): LoginSession {
  return {
    accessToken: "test-access-token",
    expiresAt: "2026-10-18T04:00:00Z",
    user: {
      id: "account-a",
      email: "reviewer@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId,
          workspaceName: "Workspace",
          workspaceType: "ORGANIZATION",
          roles: ["REVIEWER"],
          permissions,
        },
      ],
    },
  };
}
async function render() {
  await act(async () => {
    root.render(<AssessmentPolicies />);
  });
}
async function selectSavedPolicy() {
  await act(async () => {
    const select = container.querySelector<HTMLSelectElement>("select")!;
    select.value = assessment.id;
    select.dispatchEvent(new Event("change", { bubbles: true }));
  });
}
beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.session = sessionWith(["ASSESSMENT_REVIEW"]);
  mocks.workspaceId = "workspace-a";
  mocks.list.mockResolvedValue({ items: [assessment], nextCursor: null, hasMore: false });
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

describe("assessment policy permissions", () => {
  it("loads policies for reviewers and displays the selected snapshot with disabled fields", async () => {
    await render();
    expect(mocks.list).toHaveBeenCalledOnce();
    expect(container.textContent).not.toContain("Bạn không có quyền");
    expect(container.textContent).not.toContain("Tạo đề mới");
    await selectSavedPolicy();
    expect(container.textContent).toContain("Phiên bản cấu hình: 3");
    expect(container.querySelector<HTMLInputElement>('[name="title"]')!.value).toBe("Đề Toán");
    expect(container.querySelector<HTMLInputElement>('[name="durationSeconds"]')!.value).toBe(
      "1800",
    );
    expect(container.querySelector<HTMLSelectElement>('[name="feedbackReleaseMode"]')!.value).toBe(
      "MANUAL_RELEASE",
    );
    expect(container.querySelector<HTMLInputElement>('[name="opensAt"]')!.value).toBe(
      "2026-10-18T08:00",
    );
    for (const field of container.querySelectorAll("fieldset input, fieldset select")) {
      expect(field.matches(":disabled")).toBe(true);
    }
    expect(container.querySelector('button[value="save"]')).toBeNull();
    expect(container.querySelector('button[value="preview"]')).toBeNull();
    await act(async () => {
      container
        .querySelector("form")!
        .dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    });
    expect(mocks.configure).not.toHaveBeenCalled();
    expect(mocks.preview).not.toHaveBeenCalled();
  });
  it("allows reviewers to read additional pages", async () => {
    mocks.list.mockResolvedValueOnce({
      items: [assessment],
      nextCursor: "next-page",
      hasMore: true,
    });
    await render();
    const more = Array.from(container.querySelectorAll("button")).find(
      (button) => button.textContent === "Tải thêm đề",
    )!;
    await act(async () => more.click());
    expect(mocks.list).toHaveBeenLastCalledWith("next-page");
  });
  it("shows a read-only empty state without a creation form", async () => {
    mocks.list.mockResolvedValueOnce({ items: [], nextCursor: null, hasMore: false });
    await render();
    expect(container.textContent).toContain("Chưa có đề để xem.");
    expect(container.querySelector("form")).toBeNull();
  });
  it.each([{ permissions: [] }, { permissions: ["ASSESSMENT_READ"] }])(
    "denies users without configuration read permissions: %j",
    async ({ permissions }) => {
      mocks.session = sessionWith(permissions);
      await render();
      expect(container.textContent).toContain("Bạn không có quyền xem cấu hình");
      expect(mocks.list).not.toHaveBeenCalled();
    },
  );
  it("does not use review permissions from another workspace", async () => {
    mocks.session = sessionWith(["ASSESSMENT_REVIEW"], "workspace-b");
    await render();
    expect(container.textContent).toContain("Bạn không có quyền xem cấu hình");
    expect(mocks.list).not.toHaveBeenCalled();
  });
  it("retains editable controls and save/preview actions for managers", async () => {
    mocks.session = sessionWith(["ASSESSMENT_MANAGE"]);
    await render();
    expect(mocks.list).toHaveBeenCalledOnce();
    expect(container.textContent).toContain("Tạo đề mới");
    await selectSavedPolicy();
    expect(container.querySelector("fieldset")!.disabled).toBe(false);
    expect(container.querySelector('button[value="save"]')).not.toBeNull();
    expect(container.querySelector('button[value="preview"]')).not.toBeNull();
  });
});
