// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import { MemoryRouter } from "react-router-dom";
import type { LoginSession } from "@teachmate/auth";
import type { Assessment, AssessmentPublicationSummary } from "./api";
import { AssessmentPolicies } from "./AssessmentPolicies";

const mocks = vi.hoisted(() => ({
  session: null as LoginSession | null,
  workspaceId: "workspace-a",
  list: vi.fn(),
  get: vi.fn(),
  configure: vi.fn(),
  preview: vi.fn(),
  items: vi.fn(),
  latestPublication: null as AssessmentPublicationSummary | null,
  listAssignments: vi.fn(),
  diagnosticScope: vi.fn(),
}));
vi.mock("@teachmate/auth/react", async () => ({
  hasPermission: (await import("@teachmate/auth")).hasPermission,
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", async (importOriginal) => ({
  ...(await importOriginal<typeof import("./api")>()),
  assessmentApi: () => ({
    list: mocks.list,
    get: mocks.get,
    configure: mocks.configure,
    preview: mocks.preview,
    items: mocks.items,
    publication: () => Promise.resolve({ policy: assessment.policySnapshot.policy }),
    readiness: (assessmentId: string) =>
      Promise.resolve({
        assessmentId,
        policyVersion: 3,
        itemsVersion: 0,
        itemCount: 0,
        totalPoints: 0,
        opensAt: "2026-10-18T01:00:00Z",
        closesAt: "2026-10-18T03:00:00Z",
        blockers: [],
        warnings: [],
        latestPublication: mocks.latestPublication,
        hasUnpublishedChanges: true,
      }),
    blueprint: () =>
      Promise.resolve({
        assessmentId: "assessment-a",
        blueprintVersion: 0,
        itemsVersion: 0,
        pointsPerItem: 1,
        totalQuestionCount: 0,
        cells: [],
        latestGeneration: null,
      }),
  }),
}));
vi.mock("../assignments/api", () => ({
  assignmentApi: () => ({ list: mocks.listAssignments, diagnosticScope: mocks.diagnosticScope }),
}));

const assessment: Assessment = {
  id: "assessment-a",
  workspaceId: "workspace-a",
  title: "Đề Toán",
  type: "QUIZ",
  status: "DRAFT",
  ownerId: "teacher-a",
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
async function render(initialPath = "/assessments") {
  await act(async () => {
    root.render(
      <MemoryRouter initialEntries={[initialPath]}>
        <AssessmentPolicies />
      </MemoryRouter>,
    );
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
  mocks.latestPublication = null;
  mocks.listAssignments.mockReset();
  mocks.diagnosticScope.mockReset();
  mocks.items.mockResolvedValue({
    assessmentId: assessment.id,
    itemsVersion: 0,
    items: [],
    itemCount: 0,
    totalPoints: 0,
    totalExpectedTimeSeconds: 0,
  });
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
  it("opens a published assessment from its URL without crypto.randomUUID", async () => {
    vi.stubGlobal("crypto", { getRandomValues: crypto.getRandomValues.bind(crypto) });
    const id = "11111111-1111-4111-8111-111111111111";
    mocks.session = sessionWith(["ASSESSMENT_REVIEW", "LEARNER_ANALYTICS_READ"]);
    mocks.latestPublication = {
      id: "publication-a",
      revisionNumber: 2,
      policyVersion: 3,
      itemsVersion: 1,
      publishedBy: "teacher-a",
      publishedAt: "2026-10-17T01:00:00Z",
    };
    mocks.list.mockResolvedValue({
      items: [{ ...assessment, id, status: "PUBLISHED" }],
      nextCursor: null,
    });
    await render(`/assessments?assessmentId=${id}`);

    expect(container.querySelector("select")?.value).toBe(id);
    expect(
      container
        .querySelector('[data-testid="assessment-item-analysis-link"]')
        ?.getAttribute("href"),
    ).toBe(`/assessments/${id}/publications/publication-a/item-analysis`);
    expect(mocks.get).not.toHaveBeenCalled();
  });

  it("opens the latest published item analysis only for reviewers with analytics access", async () => {
    mocks.session = sessionWith(["ASSESSMENT_REVIEW", "LEARNER_ANALYTICS_READ"]);
    mocks.latestPublication = {
      id: "publication-a",
      revisionNumber: 2,
      policyVersion: 3,
      itemsVersion: 1,
      publishedBy: "teacher-a",
      publishedAt: "2026-10-17T01:00:00Z",
    };
    mocks.list.mockResolvedValue({
      items: [{ ...assessment, status: "PUBLISHED" }],
      nextCursor: null,
    });
    await render();
    await selectSavedPolicy();

    const analysis = "/assessments/assessment-a/publications/publication-a/item-analysis";
    expect(container.querySelector(`a[href="${analysis}"]`)?.textContent).toContain(
      "Phân tích câu hỏi",
    );

    mocks.session = sessionWith(["ASSESSMENT_REVIEW"]);
    await render();
    expect(container.querySelector(`a[href="${analysis}"]`)).toBeNull();
  });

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

  it("opens a linked assessment even when it is outside the first page", async () => {
    const id = "11111111-1111-4111-8111-111111111111";
    mocks.get.mockResolvedValueOnce({ ...assessment, id, title: "Đề ôn tập đã phát hành" });
    await render(`/assessments?assessmentId=${id}`);
    expect(mocks.get).toHaveBeenCalledExactlyOnceWith(id);
    expect(container.querySelector("select")?.value).toBe(id);
    expect(input("title").value).toBe("Đề ôn tập đã phát hành");
  });

  it("opens a linked diagnostic scope without crypto.randomUUID", async () => {
    vi.stubGlobal("crypto", { getRandomValues: crypto.getRandomValues.bind(crypto) });
    const id = "11111111-1111-4111-8111-111111111111";
    mocks.session = sessionWith(["ASSESSMENT_REVIEW", "CLASSROOM_READ"]);
    mocks.list.mockResolvedValueOnce({
      items: [{ ...assessment, id, status: "PUBLISHED" }],
      nextCursor: null,
      hasMore: false,
    });
    mocks.latestPublication = {
      id: "published-a",
      revisionNumber: 1,
      policyVersion: 3,
      itemsVersion: 1,
      publishedBy: "teacher-a",
      publishedAt: "2026-10-18T01:00:00Z",
    };
    mocks.listAssignments.mockResolvedValue([
      {
        id: "extra",
        assessmentId: id,
        publicationId: "published-a",
        classroomId: "classroom-a",
        kind: "SUPPLEMENTARY",
        targetType: "STUDENTS",
        opensAt: "2026-10-18T01:00:00Z",
        closesAt: "2026-10-18T03:00:00Z",
        assignedAt: "2026-10-18T01:00:00Z",
        recipientCount: 1,
        conceptIds: ["ham-so"],
      },
    ]);
    mocks.diagnosticScope.mockResolvedValue({
      conceptsConfirmedAt: "2026-10-18T01:00:00Z",
      questionCount: 2,
      outOfScopeQuestionCount: 0,
      uncoveredConceptIds: [],
      concepts: [{ conceptId: "ham-so", name: "Hàm số bậc nhất", questionCount: 2 }],
    });

    await render(`/assessments?assessmentId=${id}&diagnosticScope=extra`);
    expect(mocks.listAssignments).toHaveBeenCalledExactlyOnceWith(id);
    expect(mocks.diagnosticScope).toHaveBeenCalledExactlyOnceWith(
      id,
      "extra",
      expect.any(AbortSignal),
    );
    expect(
      container
        .querySelector('[data-diagnostic-scope-toggle="extra"]')
        ?.getAttribute("aria-expanded"),
    ).toBe("true");
    expect(container.textContent).toContain("Phạm vi đã xác nhận · 1 concept · 2 câu");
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

async function changeType(type: string) {
  await act(async () => {
    const select = container.querySelector<HTMLSelectElement>('[name="type"]')!;
    select.value = type;
    select.dispatchEvent(new Event("change", { bubbles: true }));
  });
}
function input(name: string) {
  return container.querySelector<HTMLInputElement>(`[name="${name}"]`)!;
}
async function submitForm(action = "save") {
  await act(async () => {
    const button = container.querySelector<HTMLButtonElement>(`button[value="${action}"]`)!;
    container
      .querySelector("form")!
      .dispatchEvent(
        new SubmitEvent("submit", { bubbles: true, cancelable: true, submitter: button }),
      );
  });
}

describe("assessment types and draft lifecycle", () => {
  beforeEach(() => {
    mocks.session = sessionWith(["ASSESSMENT_MANAGE"]);
  });

  it("labels the diagnostic type neutrally and keeps the DIAGNOSTIC API value", async () => {
    await render();
    const type = container.querySelector<HTMLSelectElement>('[name="type"]')!;
    expect(
      Array.from(type.options).find((option) => option.value === "DIAGNOSTIC")?.textContent,
    ).toBe("Kiểm tra chẩn đoán");
    await changeType("DIAGNOSTIC");
    input("title").value = "Ôn tập hàm số";
    input("opensAt").value = "2099-01-01T08:00";
    input("closesAt").value = "2099-01-02T08:00";
    mocks.configure.mockResolvedValueOnce({ ...assessment, type: "DIAGNOSTIC", warnings: [] });
    await submitForm();
    expect(mocks.configure).toHaveBeenCalledWith(
      expect.any(String),
      "Ôn tập hàm số",
      "DIAGNOSTIC",
      0,
      expect.objectContaining({ durationSeconds: 1800, feedbackDetailLevel: "SCORE_ONLY" }),
    );
  });

  it.each([
    ["QUIZ", "900", "1", "120", "AFTER_FINAL_SUBMISSION", "SCORE_AND_CORRECTNESS", true],
    ["HOMEWORK", "", "3", "300", "AFTER_FINAL_SUBMISSION", "FULL_EXPLANATION", false],
    ["DIAGNOSTIC", "1800", "1", "120", "AFTER_FINAL_SUBMISSION", "SCORE_ONLY", true],
    ["MOCK", "3600", "1", "120", "AFTER_WINDOW_CLOSE", "SCORE_AND_CORRECTNESS", true],
    ["DRILL", "600", "3", "120", "AFTER_FINAL_SUBMISSION", "FULL_EXPLANATION", true],
  ])(
    "prefills the approved v1 preset for %s without inventing a schedule",
    async (type, duration, attempts, grace, release, detail, shuffle) => {
      await render();
      input("title").value = "Đề đang soạn";
      await changeType(String(type));
      expect(input("title").value).toBe("Đề đang soạn");
      expect(input("durationSeconds").value).toBe(duration);
      expect(input("unlimitedDuration").checked).toBe(type === "HOMEWORK");
      expect(input("durationSeconds").hidden).toBe(type === "HOMEWORK");
      if (type === "HOMEWORK") {
        expect(input("durationSeconds").disabled).toBe(true);
        expect(
          container.querySelector('[aria-labelledby="assessment-duration-label"]')!.textContent,
        ).toContain("Không giới hạn");
      }
      expect(input("maxAttempts").value).toBe(attempts);
      expect(input("reconnectGraceSeconds").value).toBe(grace);
      expect(
        container.querySelector<HTMLSelectElement>('[name="feedbackReleaseMode"]')!.value,
      ).toBe(release);
      expect(
        container.querySelector<HTMLSelectElement>('[name="feedbackDetailLevel"]')!.value,
      ).toBe(detail);
      expect(input("shuffleQuestions").checked).toBe(shuffle);
      expect(input("shuffleAnswers").checked).toBe(shuffle);
      expect(input("opensAt").value).toBe("");
      expect(input("closesAt").value).toBe("");
    },
  );

  it("groups the unlimited checkbox with duration and restores the teacher's value when toggled off", async () => {
    await render();
    input("durationSeconds").value = "1200";
    const group = container.querySelector('[aria-labelledby="assessment-duration-label"]')!;
    expect(group.contains(input("durationSeconds"))).toBe(true);
    expect(group.contains(input("unlimitedDuration"))).toBe(true);
    await act(async () => input("unlimitedDuration").click());
    expect(input("durationSeconds").hidden).toBe(true);
    expect(input("durationSeconds").required).toBe(false);
    await act(async () => input("unlimitedDuration").click());
    expect(input("durationSeconds").hidden).toBe(false);
    expect(input("durationSeconds").disabled).toBe(false);
    expect(input("durationSeconds").required).toBe(true);
    expect(input("durationSeconds").value).toBe("1200");
  });

  it("saves an unlimited homework draft, reopens it and keeps teacher overrides", async () => {
    await render();
    await changeType("HOMEWORK");
    input("title").value = "Bài tập tuần";
    input("opensAt").value = "2026-10-18T08:00";
    input("closesAt").value = "2026-10-19T08:00";
    input("maxAttempts").value = "5";
    const saved: Assessment = {
      ...assessment,
      title: "Bài tập tuần",
      type: "HOMEWORK",
      policySnapshot: {
        ...assessment.policySnapshot,
        version: 1,
        policy: { ...assessment.policySnapshot.policy, durationSeconds: 0, maxAttempts: 5 },
      },
    };
    mocks.configure.mockResolvedValueOnce({ ...saved, warnings: [] });
    await submitForm();
    expect(mocks.configure).toHaveBeenCalledWith(
      expect.any(String),
      "Bài tập tuần",
      "HOMEWORK",
      0,
      expect.objectContaining({
        durationSeconds: 0,
        maxAttempts: 5,
        reconnectGraceSeconds: 300,
        opensAt: "2026-10-18T01:00:00.000Z",
        closesAt: "2026-10-19T01:00:00.000Z",
      }),
    );
    expect(container.textContent).toContain("Đã lưu phiên bản cấu hình 1");
    expect(input("maxAttempts").value).toBe("5");
    expect(input("unlimitedDuration").checked).toBe(true);
    expect(container.querySelector("fieldset")!.disabled).toBe(false);
  });

  it("changing a saved draft type preserves all current fields and uses its version", async () => {
    await render();
    await selectSavedPolicy();
    input("maxAttempts").value = "4";
    await changeType("HOMEWORK");
    expect(container.querySelector<HTMLSelectElement>('[name="type"]')!.disabled).toBe(false);
    expect(input("durationSeconds").value).toBe("1800");
    expect(input("maxAttempts").value).toBe("4");
    expect(input("unlimitedDuration").checked).toBe(false);
    expect(container.querySelector<HTMLSelectElement>('[name="feedbackReleaseMode"]')!.value).toBe(
      "MANUAL_RELEASE",
    );
    mocks.configure.mockResolvedValueOnce({
      ...assessment,
      type: "HOMEWORK",
      warnings: [],
      policySnapshot: { ...assessment.policySnapshot, version: 4 },
    });
    await submitForm();
    expect(mocks.configure).toHaveBeenCalledWith(
      assessment.id,
      assessment.title,
      "HOMEWORK",
      3,
      expect.objectContaining({
        durationSeconds: 1800,
        maxAttempts: 4,
        feedbackReleaseMode: "MANUAL_RELEASE",
      }),
    );
  });

  it("allows editing a published working copy", async () => {
    mocks.list.mockResolvedValueOnce({
      items: [{ ...assessment, status: "PUBLISHED" }],
      hasMore: false,
      nextCursor: null,
    });
    await render();
    await selectSavedPolicy();
    expect(container.querySelector("fieldset")!.disabled).toBe(false);
    expect(container.querySelector('button[value="save"]')).not.toBeNull();
    expect(container.textContent).toContain("chỉ áp dụng khi phát hành lại");
    await submitForm();
    expect(mocks.configure).toHaveBeenCalled();
  });

  it("rejects an invalid availability window before sending a draft", async () => {
    await render();
    input("opensAt").value = "2026-10-18T10:00";
    input("closesAt").value = "2026-10-18T08:00";
    await submitForm();
    expect(container.textContent).toContain("Giờ kết thúc phải sau giờ bắt đầu.");
    expect(mocks.configure).not.toHaveBeenCalled();
  });
});

async function changeMode(mode: string) {
  await act(async () => {
    const select = container.querySelector<HTMLSelectElement>('[name="repetitionMode"]')!;
    select.value = mode;
    select.dispatchEvent(new Event("change", { bubbles: true }));
  });
}
describe("question repetition configuration", () => {
  beforeEach(() => {
    mocks.session = sessionWith(["ASSESSMENT_MANAGE"]);
  });
  it("labels the mode and enables only inputs applicable to that mode", async () => {
    await render();
    await selectSavedPolicy();
    const mode = container.querySelector<HTMLSelectElement>('[name="repetitionMode"]')!;
    expect(mode.closest("label")!.textContent).toContain("Chế độ lặp câu hỏi");
    expect(mode.value).toBe("ALLOW_REPEAT");
    const percent = container.querySelector<HTMLInputElement>('[name="unseenPercent"]')!;
    const days = container.querySelector<HTMLInputElement>('[name="minReuseIntervalDays"]')!;
    const limit = container.querySelector<HTMLInputElement>('[name="maxExposuresPerStudent"]')!;
    expect(percent.disabled).toBe(true);
    await changeMode("MIXED");
    expect(percent.disabled).toBe(false);
    expect(percent.required).toBe(true);
    await changeMode("UNSEEN_ONLY");
    expect(percent.disabled).toBe(true);
    expect(days.disabled).toBe(true);
    expect(limit.disabled).toBe(true);
    await changeMode("PREVIOUSLY_INCORRECT");
    expect(days.disabled).toBe(false);
    expect(limit.disabled).toBe(false);
  });
  it("sends null for empty or disabled inputs and preserves zero days", async () => {
    mocks.configure.mockResolvedValue({ ...assessment, warnings: [] });
    await render();
    await selectSavedPolicy();
    await submitForm();
    expect(mocks.configure.mock.calls[0][4].repetition).toEqual({
      mode: "ALLOW_REPEAT",
      unseenPercent: null,
      minReuseIntervalDays: null,
      maxExposuresPerStudent: null,
    });
    container.querySelector<HTMLInputElement>('[name="minReuseIntervalDays"]')!.value = "0";
    await submitForm();
    expect(mocks.configure.mock.calls[1][4].repetition.minReuseIntervalDays).toBe(0);
    await changeMode("UNSEEN_ONLY");
    await submitForm();
    expect(mocks.configure.mock.calls[2][4].repetition).toEqual({
      mode: "UNSEEN_ONLY",
      unseenPercent: null,
      minReuseIntervalDays: null,
      maxExposuresPerStudent: null,
    });
  });
  it("validates mixed percentage before submitting and sends a valid ratio", async () => {
    await render();
    await selectSavedPolicy();
    await changeMode("MIXED");
    await submitForm();
    expect(mocks.configure).not.toHaveBeenCalled();
    expect(container.textContent).toContain("Tỷ lệ câu chưa gặp phải từ 1 đến 99%");
    container.querySelector<HTMLInputElement>('[name="unseenPercent"]')!.value = "70";
    mocks.configure.mockResolvedValue({
      ...assessment,
      warnings: ["MIXED_RATIO_MAY_REDUCE_COVERAGE"],
    });
    await submitForm();
    expect(mocks.configure.mock.calls[0][4].repetition.unseenPercent).toBe(70);
    expect(container.textContent).toContain("thông báo tỷ lệ đã đổi cho giáo viên");
  });
  it("shows nested backend validation beside the interval input", async () => {
    mocks.configure.mockRejectedValue(
      new ApiError(422, {
        detail: "Cấu hình không hợp lệ",
        code: "INVALID_ASSESSMENT_POLICY",
        errors: [
          {
            field: "/policy/repetition/minReuseIntervalDays",
            code: "INVALID_VALUE",
            message: "Khoảng cách tối thiểu phải từ 0 đến 365 ngày.",
          },
        ],
      }),
    );
    await render();
    await selectSavedPolicy();
    await submitForm();
    const label = container.querySelector('[name="minReuseIntervalDays"]')!.closest("label")!;
    expect(label.querySelector('[role="alert"]')?.textContent).toContain("0 đến 365 ngày");
  });
  it("initializes saved repetition and previews summary and coverage warning", async () => {
    const policy = {
      ...assessment.policySnapshot.policy,
      repetition: {
        mode: "MIXED" as const,
        unseenPercent: 70,
        minReuseIntervalDays: 14,
        maxExposuresPerStudent: 3,
      },
    };
    mocks.list.mockResolvedValue({
      items: [{ ...assessment, policySnapshot: { ...assessment.policySnapshot, policy } }],
      nextCursor: null,
      hasMore: false,
    });
    mocks.preview.mockResolvedValue({
      policy,
      serverTime: "2026-10-28T01:00:00Z",
      availabilityStatus: "CLOSED",
      canStartNow: false,
      hypotheticalStartAt: null,
      hypotheticalDeadlineAt: null,
      latestFullDurationStartAt: null,
      warnings: ["UNSEEN_ONLY_MAY_REDUCE_COVERAGE"],
    });
    await render();
    await selectSavedPolicy();
    expect(container.querySelector<HTMLSelectElement>('[name="repetitionMode"]')!.value).toBe(
      "MIXED",
    );
    await submitForm("preview");
    expect(container.textContent).toContain("70% câu chưa gặp");
    expect(container.textContent).toContain("không tự dùng câu đã gặp");
  });
});
