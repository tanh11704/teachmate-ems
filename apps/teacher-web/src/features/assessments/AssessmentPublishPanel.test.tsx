// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { beforeEach, afterEach, describe, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { Assessment, PublicationReadiness, AssessmentPublication } from "./api";
import { AssessmentPublishPanel } from "./AssessmentPublishPanel";
import { useAssessmentPublication } from "./useAssessmentPublication";
import { AssessmentPublishBar } from "./AssessmentPublishBar";
const mocks = vi.hoisted(() => ({
  session: null as LoginSession | null,
  workspaceId: "workspace-a",
  readiness: vi.fn(),
  publish: vi.fn(),
}));
vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  assessmentApi: () => ({ readiness: mocks.readiness, publish: mocks.publish }),
}));
const assessment = {
  id: "assessment-a",
  status: "DRAFT",
  policySnapshot: { version: 1 },
} as Assessment;
const ready: PublicationReadiness = {
  assessmentId: "assessment-a",
  policyVersion: 1,
  itemsVersion: 2,
  itemCount: 2,
  totalPoints: 10,
  serverTime: "2026-11-16T01:00:00Z",
  availabilityStatus: "OPEN",
  opensAt: "2026-11-16T00:00:00Z",
  closesAt: "2026-11-16T03:00:00Z",
  blockers: [],
  warnings: [],
  latestPublication: null,
  hasUnpublishedChanges: true,
};
const published = {
  id: "publication-a",
  revisionNumber: 1,
  policyVersion: 1,
  itemsVersion: 2,
  publishedAt: "2026-11-16T01:00:00Z",
} as AssessmentPublication;
let container: HTMLDivElement, root: Root;
const onPublished = vi.fn();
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

function Harness() {
  const state = useAssessmentPublication(assessment, 0, onPublished);
  return (
    <>
      <AssessmentPublishBar state={state} />
      <AssessmentPublishPanel assessment={assessment} state={state} />
    </>
  );
}
async function render() {
  await act(async () => root.render(<Harness />));
}
function button(label: string) {
  return Array.from(document.querySelectorAll("button")).find((b) => b.textContent === label);
}
async function click(label: string) {
  await act(async () => button(label)!.click());
}
beforeEach(() => {
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  Object.defineProperty(HTMLDialogElement.prototype, "showModal", {
    configurable: true,
    value: function (this: HTMLDialogElement) {
      this.open = true;
    },
  });
  Object.defineProperty(HTMLDialogElement.prototype, "close", {
    configurable: true,
    value: function (this: HTMLDialogElement) {
      this.open = false;
    },
  });
  vi.clearAllMocks();
  permissions(["ASSESSMENT_MANAGE", "CONTENT_READ", "CONTENT_AUTHOR"]);
  mocks.readiness.mockResolvedValue(ready);
  mocks.publish.mockResolvedValue(published);
  container = document.createElement("div");
  document.body.appendChild(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
});
describe("assessment publication", () => {
  it("shows loading then a ready checklist", async () => {
    let resolve!: (r: PublicationReadiness) => void;
    mocks.readiness.mockReturnValue(
      new Promise<PublicationReadiness>((r) => {
        resolve = r;
      }),
    );
    await render();
    expect(container.textContent).toContain("Đang kiểm tra đề…");
    await act(async () => resolve(ready));
    expect(button("Phát hành đề")!.disabled).toBe(false);
  });
  it("blocks publication and identifies the question position", async () => {
    mocks.readiness.mockResolvedValue({
      ...ready,
      blockers: [
        {
          code: "ITEM_VERSION_OUTDATED",
          field: "/items/1/questionVersion",
          message: "Cập nhật câu hỏi.",
        },
      ],
    });
    await render();
    expect(button("Phát hành đề")!.disabled).toBe(true);
    expect(container.textContent).toContain("Câu 2");
    expect(container.textContent).toContain("Khắc phục");
  });
  it("links non-item blockers to the section that fixes them", async () => {
    mocks.readiness.mockResolvedValue({
      ...ready,
      blockers: [
        { code: "WINDOW_ALREADY_CLOSED", field: "/policy/closesAt", message: "Lịch đã đóng." },
      ],
    });
    await render();
    const link = [...container.querySelectorAll("a")].find((a) =>
      a.textContent?.includes("Sửa lịch"),
    );
    expect(link?.getAttribute("href")).toBe("#assessment-schedule");
    expect(container.textContent).toContain("Đạt 3/4 điều kiện");
  });
  it("shows the empty illustration instead of a no-items blocker card", async () => {
    mocks.readiness.mockResolvedValue({
      ...ready,
      itemCount: 0,
      totalPoints: 0,
      blockers: [{ code: "ASSESSMENT_HAS_NO_ITEMS", field: "/items", message: "Chưa có câu." }],
    });
    await render();
    expect(container.textContent).toContain("Đề chưa có câu hỏi.");
    expect(container.textContent).not.toContain("Chưa có câu.");
    expect(button("Phát hành đề")!.disabled).toBe(true);
  });
  it("summarizes status in the sticky bar and opens the same confirm dialog", async () => {
    await render();
    const bar = container.querySelector('[aria-label="Trạng thái phát hành"]')!;
    expect(bar.textContent).toContain("Sẵn sàng phát hành");
    await click("Phát hành…");
    expect(document.body.textContent).toContain("kể cả câu hỏi riêng tư");
    expect(mocks.readiness).toHaveBeenCalledOnce();
  });
  it("shows the blocker count in the sticky bar", async () => {
    mocks.readiness.mockResolvedValue({
      ...ready,
      blockers: [
        { code: "WINDOW_ALREADY_CLOSED", field: "/policy/closesAt", message: "Lịch đã đóng." },
        { code: "FEEDBACK_FROZEN", field: "/policy", message: "Đã khoá." },
      ],
    });
    await render();
    const bar = container.querySelector('[aria-label="Trạng thái phát hành"]')!;
    expect(bar.textContent).toContain("2 mục cần xử lý");
    expect(bar.querySelector("button")).toBeNull();
  });
  it("confirms private pins, shows pending and a clear success", async () => {
    let resolve!: (p: AssessmentPublication) => void;
    mocks.publish.mockReturnValue(
      new Promise<AssessmentPublication>((r) => {
        resolve = r;
      }),
    );
    await render();
    await click("Phát hành đề");
    expect(document.body.textContent).toContain("kể cả câu hỏi riêng tư");
    expect(document.body.textContent).toContain(
      "Bài làm và giao bài đang dùng bản cũ không thay đổi.",
    );
    await click("Phát hành");
    expect(button("Đang phát hành…")!.disabled).toBe(true);
    await act(async () => resolve(published));
    expect(container.textContent).toContain("Đã phát hành bản 1 lúc");
    expect(onPublished).toHaveBeenCalledOnce();
  });
  it("reuses publication UUID after ambiguous network failure", async () => {
    mocks.publish.mockRejectedValueOnce(new Error("Mất mạng"));
    await render();
    await click("Phát hành đề");
    await click("Phát hành");
    expect(container.textContent).toContain("Mất mạng");
    await click("Phát hành đề");
    await click("Phát hành");
    expect(mocks.publish.mock.calls[0][1]).toBe(mocks.publish.mock.calls[1][1]);
  });
  it("shows conflicts with reload and disables publishing", async () => {
    mocks.publish.mockRejectedValueOnce(new ApiError(409, { detail: "Đề thay đổi" }));
    await render();
    await click("Phát hành đề");
    await click("Phát hành");
    expect(button("Tải lại")).toBeDefined();
    expect(button("Phát hành đề")!.disabled).toBe(true);
    await click("Tải lại");
    expect(mocks.readiness).toHaveBeenCalledTimes(2);
  });
  it("maps server 422 violations back into checklist blockers", async () => {
    mocks.publish.mockRejectedValueOnce(
      new ApiError(422, {
        errors: [
          {
            code: "ASSESSMENT_ITEM_NOT_READY",
            field: "/items/0/questionId",
            message: "Câu chưa sẵn sàng",
          },
        ],
      }),
    );
    await render();
    await click("Phát hành đề");
    await click("Phát hành");
    expect(container.textContent).toContain("Câu 1");
    expect(container.textContent).toContain("Câu chưa sẵn sàng");
    expect(button("Phát hành đề")!.disabled).toBe(true);
  });
  it("keeps reviewers and managers without author permission read-only", async () => {
    permissions(["ASSESSMENT_REVIEW"]);
    await render();
    expect(button("Phát hành đề")).toBeUndefined();
    expect(container.textContent).toContain("Bạn chỉ có quyền xem kết quả kiểm tra.");
    permissions(["ASSESSMENT_MANAGE", "CONTENT_READ"]);
    await render();
    expect(button("Phát hành đề")).toBeUndefined();
  });
  it("shows load failure and retries", async () => {
    mocks.readiness.mockRejectedValueOnce(new Error("Không tải được"));
    await render();
    expect(container.textContent).toContain("Không tải được");
    await click("Thử lại");
    expect(button("Phát hành đề")!.disabled).toBe(false);
  });
});
