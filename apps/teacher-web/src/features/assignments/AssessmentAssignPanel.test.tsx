// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import type { Assessment, AssessmentPublicationSummary } from "../assessments/api";
import type { AssessmentAssignment } from "./api";
import { AssessmentAssignPanel } from "./AssessmentAssignPanel";

const mocks = vi.hoisted(() => ({
  session: null as LoginSession | null,
  workspaceId: "workspace-a",
  list: vi.fn(),
  assign: vi.fn(),
  diagnosticScope: vi.fn(),
  publication: vi.fn(),
  classrooms: vi.fn(),
  roster: vi.fn(),
}));
vi.mock("@teachmate/auth/react", () => ({
  useAuthSession: () => ({ session: mocks.session }),
  useActiveWorkspace: () => ({ activeWorkspace: { workspaceId: mocks.workspaceId } }),
}));
vi.mock("./api", () => ({
  assignmentApi: () => ({
    list: mocks.list,
    assign: mocks.assign,
    diagnosticScope: mocks.diagnosticScope,
  }),
}));
vi.mock("../assessments/api", async (original) => ({
  ...(await original<typeof import("../assessments/api")>()),
  assessmentApi: () => ({ publication: mocks.publication }),
}));
vi.mock("../classrooms/api", () => ({
  listClassrooms: mocks.classrooms,
  listClassroomEnrollments: mocks.roster,
}));
vi.mock("../questions/ConceptPicker", () => ({
  ConceptPicker: ({
    error,
    onChange,
  }: {
    error?: string;
    onChange: (c: unknown[], p: null) => void;
  }) => (
    <fieldset data-concept-picker="">
      <legend>Khái niệm trong chương trình</legend>
      {error && <p>{error}</p>}
      <button
        type="button"
        onClick={() =>
          onChange(
            [
              {
                conceptId: "concept-a",
                name: "Hàm số",
                subjectName: null,
                chapterName: null,
                lessonName: null,
                source: "WORKSPACE",
                selectable: true,
              },
            ],
            null,
          )
        }
      >
        Chọn concept mẫu
      </button>
    </fieldset>
  ),
}));

const assessment = { id: "assessment-a", policySnapshot: { version: 1 } } as Assessment;
const publication: AssessmentPublicationSummary = {
  id: "publication-a",
  revisionNumber: 2,
  policyVersion: 1,
  itemsVersion: 1,
  publishedBy: "teacher",
  publishedAt: "2026-11-20T00:00:00Z",
};
const classroom = {
  id: "classroom-a",
  workspaceId: "workspace-a",
  name: "Lớp 10A1",
  subject: "Toán",
  gradeLevel: "10",
  joinCode: "ABC",
  status: "ACTIVE",
  createdAt: "",
  updatedAt: "",
  activeEnrollmentCount: 3,
};
const student = (id: string, name: string | null, status = "ACTIVE") => ({
  id,
  studentDisplayName: name,
  studentMaskedEmail: `${id}@e***.test`,
  studentEmail: null,
  status,
  joinedAt: "2026-11-01T00:00:00Z",
});
const rosterPage = {
  items: [
    student("enrollment-a", "Nguyễn An"),
    student("enrollment-b", null),
    student("enrollment-c", "Trần Bình"),
    student("enrollment-d", "Lê Cường", "REMOVED"),
  ],
  page: 0,
  size: 100,
  totalItems: 4,
  totalPages: 1,
  hasNext: false,
};
const classAssignment: AssessmentAssignment = {
  id: "assignment-a",
  assessmentId: "assessment-a",
  publicationId: "publication-a",
  classroomId: "classroom-a",
  kind: "STANDARD",
  targetType: "CLASSROOM",
  groupLabel: null,
  opensAt: "2099-01-01T01:00:00Z",
  closesAt: "2099-01-01T03:00:00Z",
  recipientCount: 2,
  recipients: [],
  conceptIds: [],
  conceptsConfirmedBy: null,
  conceptsConfirmedAt: null,
  assignedBy: "teacher",
  assignedAt: "2026-11-21T00:00:00Z",
  lateJoinerEnrollmentIds: ["enrollment-c"],
};
let container: HTMLDivElement, root: Root;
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
const teacher = ["ASSESSMENT_MANAGE", "CLASSROOM_MANAGE", "CLASSROOM_READ"];
async function render(pub: AssessmentPublicationSummary | null = publication) {
  await act(async () =>
    root.render(<AssessmentAssignPanel assessment={assessment} publication={pub} />),
  );
}
const buttons = (label: string) =>
  Array.from(document.querySelectorAll("button")).filter((b) => b.textContent === label);
async function click(element: HTMLElement | undefined) {
  if (!element) throw new Error("element not found");
  await act(async () => element.click());
}
const submit = () => click(container.querySelector<HTMLButtonElement>("button[type=submit]")!);
const confirm = () =>
  click(
    Array.from(document.querySelector("dialog")!.querySelectorAll("button")).find(
      (b) => b.textContent === "Giao bài",
    ),
  );
async function change(element: HTMLInputElement | HTMLSelectElement, value: string) {
  await act(async () => {
    const proto = Object.getPrototypeOf(element) as object;
    Object.getOwnPropertyDescriptor(proto, "value")!.set!.call(element, value);
    element.dispatchEvent(
      new Event(element instanceof HTMLSelectElement ? "change" : "input", { bubbles: true }),
    );
  });
}
const radio = (label: string) =>
  Array.from(container.querySelectorAll("label"))
    .find((l) => l.textContent === label)!
    .querySelector("input")!;
const studentRow = (id: string) =>
  container.querySelector<HTMLLabelElement>(`[data-enrollment-id="${id}"]`);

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
  permissions(teacher);
  mocks.list.mockResolvedValue([]);
  mocks.classrooms.mockResolvedValue([
    classroom,
    { ...classroom, id: "classroom-x", name: "Lớp cũ", status: "ARCHIVED" },
  ]);
  mocks.roster.mockResolvedValue(rosterPage);
  mocks.publication.mockResolvedValue({
    policy: { opensAt: "2099-01-01T00:00:00Z", closesAt: "2099-01-02T00:00:00Z" },
  });
  mocks.assign.mockImplementation((_a: string, id: string, body: { targetType: string }) =>
    Promise.resolve({ ...classAssignment, id, targetType: body.targetType, recipientCount: 2 }),
  );
  container = document.createElement("div");
  document.body.appendChild(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
});

describe("assessment assignment panel", () => {
  it("asks to publish first when there is no publication", async () => {
    await render(null);
    expect(container.textContent).toContain("Phát hành đề trước khi giao bài.");
    expect(container.querySelector('a[href="#assessment-publish"]')).not.toBeNull();
    expect(mocks.list).not.toHaveBeenCalled();
    expect(mocks.assign).not.toHaveBeenCalled();
  });

  it("shows loading, then the empty state, and prefills the publication window", async () => {
    let resolve!: (value: AssessmentAssignment[]) => void;
    mocks.list.mockReturnValue(new Promise((r) => (resolve = r)));
    await render();
    expect(container.querySelector('[role="status"]')?.textContent).toContain(
      "Đang tải danh sách giao bài…",
    );
    await act(async () => resolve([]));
    expect(container.textContent).toContain("Chưa giao bài cho lớp nào.");
    const [opens, closes] = container.querySelectorAll<HTMLInputElement>(
      'input[type="datetime-local"]',
    );
    expect(opens!.value).toBe("2099-01-01T07:00");
    expect(closes!.value).toBe("2099-01-02T07:00");
    expect(container.textContent).toContain("Trong khung giờ của bản phát hành:");
    const options = Array.from(container.querySelectorAll("option")).map((o) => o.textContent);
    expect(options).toContain("Lớp 10A1 · Toán · 3 học sinh");
    expect(options).not.toContain(expect.stringContaining("Lớp cũ"));
  });

  it("re-seeds the schedule from a newer publication while keeping the class", async () => {
    await render();
    await change(container.querySelector("select")!, "classroom-a");
    mocks.publication.mockResolvedValueOnce({
      policy: { opensAt: "2099-02-01T00:00:00Z", closesAt: "2099-02-02T00:00:00Z" },
    });
    await render({ ...publication, id: "publication-b" });
    const [opens, closes] = container.querySelectorAll<HTMLInputElement>(
      'input[type="datetime-local"]',
    );
    expect(opens!.value).toBe("2099-02-01T07:00");
    expect(closes!.value).toBe("2099-02-02T07:00");
    expect(container.querySelector("select")!.value).toBe("classroom-a");
  });

  it("shows an error with retry", async () => {
    mocks.list.mockRejectedValueOnce(new Error("Không tải được."));
    await render();
    expect(container.querySelector('[role="alert"]')?.textContent).toContain("Không tải được.");
    await click(buttons("Thử lại")[0]);
    expect(mocks.list).toHaveBeenCalledTimes(2);
    expect(container.textContent).toContain("Chưa giao bài cho lớp nào.");
  });

  it("assigns a whole class after confirmation without double submit", async () => {
    let resolve!: (value: AssessmentAssignment) => void;
    mocks.assign.mockReturnValue(new Promise((r) => (resolve = r)));
    await render();
    await change(container.querySelector("select")!, "classroom-a");
    expect(studentRow("enrollment-a")).toBeNull();
    await submit();
    expect(document.querySelector("dialog")?.textContent).toContain("Giao bản 2 cho 3 học sinh?");
    const dialogConfirm = Array.from(
      document.querySelector("dialog")!.querySelectorAll("button"),
    ).find((b) => b.textContent === "Giao bài")!;
    await click(dialogConfirm);
    await click(dialogConfirm);
    expect(mocks.assign).toHaveBeenCalledTimes(1);
    const [, , body] = mocks.assign.mock.calls[0]!;
    expect(body).toMatchObject({
      publicationId: "publication-a",
      classroomId: "classroom-a",
      targetType: "CLASSROOM",
      kind: "STANDARD",
      opensAt: "2099-01-01T00:00:00.000Z",
      closesAt: "2099-01-02T00:00:00.000Z",
    });
    expect(body).not.toHaveProperty("enrollmentIds");
    const submitButton = container.querySelector<HTMLButtonElement>("button[type=submit]")!;
    expect(submitButton.disabled).toBe(true);
    expect(submitButton.textContent).toContain("Đang giao…");
    await act(async () => resolve({ ...classAssignment, recipientCount: 3 }));
    expect(container.querySelector(".blueprint-callout-success")?.textContent).toContain(
      "Đã giao cho 3 học sinh",
    );
  });

  it("toggles the checklist and group name by target, listing only active students", async () => {
    await render();
    await change(container.querySelector("select")!, "classroom-a");
    await click(radio("Nhóm") as unknown as HTMLElement);
    expect(container.querySelector('input[placeholder^="Ví dụ"]')).not.toBeNull();
    expect(studentRow("enrollment-a")?.textContent).toContain("Nguyễn An");
    expect(studentRow("enrollment-b")?.textContent).toContain("Chưa cập nhật tên");
    expect(studentRow("enrollment-d")).toBeNull();
    await click(radio("Từng học sinh") as unknown as HTMLElement);
    expect(container.querySelector('input[placeholder^="Ví dụ"]')).toBeNull();
    await click(buttons("Chọn tất cả")[0]);
    expect(container.textContent).toContain("Đã chọn 3");
    await click(radio("Cả lớp") as unknown as HTMLElement);
    expect(studentRow("enrollment-a")).toBeNull();
  });

  it("validates students, group name, window and supplementary confirmation", async () => {
    await render();
    await change(container.querySelector("select")!, "classroom-a");
    await click(radio("Nhóm") as unknown as HTMLElement);
    const [opens, closes] = container.querySelectorAll<HTMLInputElement>(
      'input[type="datetime-local"]',
    );
    await change(closes!, opens!.value);
    await submit();
    expect(container.textContent).toContain("Vui lòng chọn ít nhất 1 học sinh.");
    expect(container.textContent).toContain("Vui lòng nhập tên nhóm.");
    expect(container.textContent).toContain("Thời điểm đóng phải sau thời điểm mở.");
    expect(document.querySelector("dialog")).toBeNull();

    await change(closes!, "2099-01-03T07:00");
    await submit();
    expect(container.textContent).toContain("Thời điểm đóng phải nằm trong khung giờ");

    const supplementary = Array.from(container.querySelectorAll("label"))
      .find((l) =>
        l.textContent?.includes("Bài bổ sung (chẩn đoán tùy chọn) cho học sinh vào muộn"),
      )!
      .querySelector("input")!;
    await click(supplementary as unknown as HTMLElement);
    expect(radio("Cả lớp").disabled).toBe(true);
    await submit();
    expect(container.textContent).toContain("Chọn ít nhất 1 concept lớp đã dạy.");
    expect(container.textContent).toContain("Vui lòng xác nhận lớp đã dạy các concept này.");
    expect(mocks.assign).not.toHaveBeenCalled();
  });

  it("highlights duplicate recipients and keeps assignment retries stable without crypto.randomUUID", async () => {
    vi.stubGlobal("crypto", { getRandomValues: crypto.getRandomValues.bind(crypto) });
    const uuidV4 = /^[\da-f]{8}-[\da-f]{4}-4[\da-f]{3}-[89ab][\da-f]{3}-[\da-f]{12}$/;
    mocks.assign.mockRejectedValue(
      new ApiError(409, {
        code: "ASSIGNMENT_DUPLICATE_RECIPIENT",
        detail: "Học sinh đã nhận đề này.",
        errors: [
          {
            field: "/enrollmentIds/1",
            code: "ASSIGNMENT_DUPLICATE_RECIPIENT",
            message: "Học sinh đã nhận đề này.",
          },
        ],
      }),
    );
    await render();
    await change(container.querySelector("select")!, "classroom-a");
    await click(radio("Từng học sinh") as unknown as HTMLElement);
    await click(studentRow("enrollment-a")!.querySelector("input") as unknown as HTMLElement);
    await click(studentRow("enrollment-c")!.querySelector("input") as unknown as HTMLElement);
    await submit();
    await confirm();
    const firstId = mocks.assign.mock.calls[0]![1];
    expect(firstId).toMatch(uuidV4);
    expect(studentRow("enrollment-c")!.textContent).toContain("Học sinh đã nhận đề này.");
    expect(studentRow("enrollment-a")!.textContent).not.toContain("Học sinh đã nhận đề này.");
    expect(container.textContent).toContain("Bỏ chọn các em được đánh dấu.");
    // An unchanged retry reuses the idempotency id; editing the form rotates it.
    await submit();
    await confirm();
    expect(mocks.assign.mock.calls[1]![1]).toBe(firstId);
    await click(studentRow("enrollment-c")!.querySelector("input") as unknown as HTMLElement);
    await submit();
    await confirm();
    expect(mocks.assign.mock.calls[2]![1]).not.toBe(firstId);
    expect(mocks.assign.mock.calls[2]![1]).toMatch(uuidV4);
  });

  it("maps a window error from the server to the closing time field", async () => {
    mocks.assign.mockRejectedValue(
      new ApiError(422, {
        code: "ASSIGNMENT_WINDOW_INVALID",
        detail: "Khung giờ không hợp lệ.",
        errors: [
          { field: "/closesAt", code: "ASSIGNMENT_WINDOW_INVALID", message: "Đóng quá muộn." },
        ],
      }),
    );
    await render();
    await change(container.querySelector("select")!, "classroom-a");
    await submit();
    await confirm();
    const closes = container.querySelectorAll<HTMLInputElement>('input[type="datetime-local"]')[1]!;
    expect(closes.getAttribute("aria-invalid")).toBe("true");
    expect(container.textContent).toContain("Đóng quá muộn.");
    expect(container.querySelector('[role="alert"]')?.textContent).toContain(
      "Khung giờ không hợp lệ.",
    );
  });

  it("shows a read-only list to reviewers without the form", async () => {
    permissions(["ASSESSMENT_REVIEW", "CLASSROOM_READ"]);
    mocks.list.mockResolvedValue([classAssignment]);
    await render();
    expect(container.querySelector("form")).toBeNull();
    expect(container.textContent).toContain("Bạn chỉ có quyền xem danh sách giao bài.");
    expect(container.textContent).toContain("1 học sinh vào lớp sau khi giao");
    expect(buttons("Giao bài bổ sung")).toHaveLength(0);
    expect(mocks.classrooms).not.toHaveBeenCalled();
  });

  it("lets a reviewer open the scope of a supplementary assignment without a write action", async () => {
    permissions(["ASSESSMENT_REVIEW", "CLASSROOM_READ"]);
    const extra: AssessmentAssignment = {
      ...classAssignment,
      id: "assignment-b",
      kind: "SUPPLEMENTARY",
      targetType: "STUDENTS",
      conceptIds: ["concept-a"],
    };
    mocks.list.mockResolvedValueOnce([classAssignment, extra]);
    mocks.diagnosticScope.mockResolvedValueOnce({
      conceptsConfirmedAt: "2026-12-10T02:30:00Z",
      questionCount: 2,
      outOfScopeQuestionCount: 0,
      uncoveredConceptIds: [],
      concepts: [{ conceptId: "concept-a", name: "Hàm số", questionCount: 2 }],
    });
    await render();

    expect(container.querySelector("form")).toBeNull();
    expect(buttons("Giao bài bổ sung")).toHaveLength(0);
    expect(buttons("Xem phạm vi kiểm tra")).toHaveLength(1);
    expect(mocks.diagnosticScope).not.toHaveBeenCalled();
    await click(buttons("Xem phạm vi kiểm tra")[0]);
    expect(mocks.diagnosticScope).toHaveBeenCalledExactlyOnceWith(
      "assessment-a",
      "assignment-b",
      expect.any(AbortSignal),
    );
    expect(container.textContent).toContain("Phạm vi đã xác nhận · 1 concept · 2 câu");
    expect(mocks.assign).not.toHaveBeenCalled();
  });

  it("hides assignments from users without review or classroom read", async () => {
    permissions(["ASSESSMENT_READ", "CLASSROOM_READ"]);
    await render();
    expect(mocks.list).not.toHaveBeenCalled();
    expect(container.textContent).toContain("Bạn không có quyền xem danh sách giao bài.");
  });

  it("prefills a supplementary assignment for late joiners but waits for confirmation", async () => {
    mocks.list.mockResolvedValue([classAssignment]);
    await render();
    expect(container.textContent).toContain("Cả lớp");
    await click(buttons("Giao bài bổ sung")[0]);
    expect(container.querySelector("select")!.value).toBe("classroom-a");
    expect(radio("Từng học sinh").checked).toBe(true);
    expect(studentRow("enrollment-c")!.querySelector("input")!.checked).toBe(true);
    expect(studentRow("enrollment-a")!.querySelector("input")!.checked).toBe(false);
    expect(container.textContent).toContain("Đã chọn 1");
    expect(mocks.assign).not.toHaveBeenCalled();

    await click(buttons("Chọn concept mẫu")[0]);
    const confirmScope = Array.from(container.querySelectorAll("label"))
      .find((l) => l.textContent?.includes("Tôi xác nhận lớp đã dạy"))!
      .querySelector("input")!;
    await click(confirmScope as unknown as HTMLElement);
    await submit();
    await confirm();
    expect(mocks.assign.mock.calls[0]![2]).toMatchObject({
      targetType: "STUDENTS",
      kind: "SUPPLEMENTARY",
      enrollmentIds: ["enrollment-c"],
      conceptIds: ["concept-a"],
      conceptsConfirmed: true,
    });
  });

  it("explains the optional diagnostic and puts an uncovered-scope error in the concept picker", async () => {
    const message =
      "Đề đã chọn không có câu hỏi nào thuộc các concept đã xác nhận. Hãy chọn đề khác hoặc điều chỉnh phạm vi.";
    mocks.list.mockResolvedValueOnce([classAssignment]);
    mocks.assign.mockRejectedValueOnce(
      new ApiError(422, {
        code: "ASSIGNMENT_DIAGNOSTIC_SCOPE_UNCOVERED",
        detail: message,
        errors: [{ field: "/conceptIds", code: "ASSIGNMENT_DIAGNOSTIC_SCOPE_UNCOVERED", message }],
      }),
    );
    await render();
    expect(container.textContent).toContain(
      "Bài bổ sung (chẩn đoán tùy chọn) cho học sinh vào muộn",
    );
    expect(container.textContent).toContain("Học sinh vẫn nhận bài chung.");
    await click(buttons("Giao bài bổ sung")[0]);
    await click(buttons("Chọn concept mẫu")[0]);
    const confirmScope = Array.from(container.querySelectorAll("label"))
      .find((label) => label.textContent?.includes("Tôi xác nhận lớp đã dạy"))!
      .querySelector("input")!;
    await click(confirmScope);
    const picker = container.querySelector("[data-concept-picker]")!;
    expect(picker.textContent).not.toContain(message);
    expect(container.textContent).not.toContain("Chưa có câu hỏi");
    await submit();
    await confirm();
    expect(picker.textContent).toContain(message);
    expect(container.querySelector("dialog")).toBeNull();
    expect(mocks.diagnosticScope).not.toHaveBeenCalled();
  });
});
