// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, within } from "@testing-library/react";
import { renderToStaticMarkup } from "react-dom/server";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import type { Classroom, ClassroomStudent } from "./api";
import { RosterContent, Roster } from "./Roster";
import { useClassroomRoster } from "./useClassroomRoster";
vi.mock("./useClassroomRoster", () => ({
  useClassroomRoster: vi.fn(() => {
    throw new Error("Closed roster must not mount its data hook");
  }),
}));
beforeEach(() => {
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});

afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  vi.mocked(useClassroomRoster).mockClear();
});

it("does not mount roster fetching when the class card is initially closed", () => {
  const session: LoginSession = {
    accessToken: "test-token",
    expiresAt: "2026-10-18T12:00:00Z",
    user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
  };
  const html = renderToStaticMarkup(
    <Roster session={session} tenantId="workspace" classroomId="classroom" />,
  );
  expect(html).toContain("Danh sách học sinh");
  expect(useClassroomRoster).not.toHaveBeenCalled();
  expect(html).not.toContain("Đang tải học sinh");
});

it("renders open and closed periods in Vietnam time and explains archived history", () => {
  vi.mocked(useClassroomRoster).mockReturnValueOnce({
    data: {
      items: [
        {
          id: "enrollment",
          studentDisplayName: "An",
          studentEmail: null,
          status: "ACTIVE",
          joinedAt: "2025-09-01T00:00:00Z",
          periods: [
            {
              startedAt: "2025-09-01T00:00:00Z",
              endedAt: "2025-10-01T00:00:00Z",
              endStatus: "WITHDRAWN",
            },
            {
              startedAt: "2025-11-01T00:00:00Z",
              endedAt: "2025-12-01T00:00:00Z",
              endStatus: "REMOVED",
            },
            { startedAt: "2026-01-01T00:00:00Z", endedAt: null, endStatus: null },
          ],
        },
      ],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
      hasNext: false,
    },
    page: 0,
    error: "",
    loading: false,
    refresh: vi.fn(),
    nextPage: vi.fn(),
    previousPage: vi.fn(),
    remove: vi.fn(),
    restore: vi.fn(),
    removing: "",
  });
  const session: LoginSession = {
    accessToken: "test",
    expiresAt: "2099-01-01T00:00:00Z",
    user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
  };
  const html = renderToStaticMarkup(
    <RosterContent
      session={session}
      tenantId="workspace"
      classroomId="classroom"
      summary={{ status: "ARCHIVED" } as Classroom}
    />,
  );
  expect(html).toContain('aria-label="Lịch sử tham gia"');
  expect(html).toContain("Đã rời");
  expect(html).toContain("Đã gỡ");
  expect(html).toContain(
    `Từ ${new Date("2026-01-01T00:00:00Z").toLocaleString("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" })} đến nay`,
  );
  expect(html).toContain(
    "Lớp đã lưu trữ — danh sách giữ nguyên lịch sử, không cấp quyền truy cập.",
  );
});

it.each([false, true])(
  "shows school invite only with the effective workspace permission (%s)",
  (allowed) => {
    vi.mocked(useClassroomRoster).mockReturnValueOnce({
      data: {
        items: [
          {
            id: "active",
            studentDisplayName: "Đang học",
            studentEmail: null,
            status: "ACTIVE",
            joinedAt: "2026-10-28T00:00:00Z",
          },
          {
            id: "removed",
            studentDisplayName: "Đã gỡ",
            studentEmail: null,
            status: "REMOVED",
            joinedAt: "2026-10-28T00:00:00Z",
          },
        ],
        page: 0,
        size: 20,
        totalItems: 2,
        totalPages: 1,
        hasNext: false,
      },
      page: 0,
      error: "",
      loading: false,
      refresh: vi.fn(),
      nextPage: vi.fn(),
      previousPage: vi.fn(),
      remove: vi.fn(),
      restore: vi.fn(),
      removing: "",
    });
    const session: LoginSession = {
      accessToken: "test",
      expiresAt: "2099-01-01T00:00:00Z",
      user: {
        id: "owner",
        email: "owner@example.test",
        avatarUrl: "",
        memberships: [
          {
            workspaceId: "school",
            workspaceName: "School",
            workspaceType: "ORGANIZATION",
            roles: ["ORG_OWNER"],
            permissions: allowed ? ["GUARDIAN_LINK_SCHOOL_INVITE"] : [],
          },
        ],
      },
    };
    const html = renderToStaticMarkup(
      <RosterContent session={session} tenantId="school" classroomId="class" />,
    );
    expect((html.match(/Mời phụ huynh/g) || []).length).toBe(allowed ? 1 : 0);
  },
);

const twinRows: ClassroomStudent[] = [
  {
    id: "enroll-active",
    studentId: "account-active",
    studentDisplayName: "Minh An",
    status: "ACTIVE",
    studentEmail: null,
    joinedAt: "2026-10-28T00:00:00Z",
  },
  {
    id: "enroll-removed",
    studentId: "account-removed",
    studentDisplayName: "Khánh Linh",
    status: "REMOVED",
    studentEmail: null,
    joinedAt: "2026-10-28T00:00:00Z",
  },
  {
    id: "enroll-withdrawn",
    studentId: "account-withdrawn",
    studentDisplayName: "Gia Huy",
    status: "WITHDRAWN",
    studentEmail: null,
    joinedAt: "2026-10-28T00:00:00Z",
  },
  {
    id: "enroll-redacted",
    studentDisplayName: "Học sinh ẩn định danh",
    status: "ACTIVE",
    studentEmail: null,
    joinedAt: "2026-10-28T00:00:00Z",
  },
];

function twinRoster(permissionWorkspace: string) {
  vi.mocked(useClassroomRoster).mockReturnValue({
    data: {
      items: twinRows,
      page: 0,
      size: 20,
      totalItems: twinRows.length,
      totalPages: 1,
      hasNext: false,
    },
    page: 0,
    error: "",
    loading: false,
    refresh: vi.fn(),
    nextPage: vi.fn(),
    previousPage: vi.fn(),
    remove: vi.fn(),
    restore: vi.fn(),
    removing: "",
  });
  const session: LoginSession = {
    accessToken: "twin-test",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "teacher",
      email: "teacher@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: permissionWorkspace,
          workspaceName: "Trường minh họa",
          workspaceType: "ORGANIZATION",
          roles: ["TEACHER"],
          permissions: ["LEARNER_ANALYTICS_READ"],
        },
      ],
    },
  };
  return <RosterContent session={session} tenantId="school" classroomId="class" />;
}

it("shows progress only for identified enrollments with analytics permission in this workspace", () => {
  expect(renderToStaticMarkup(twinRoster("other-school"))).not.toContain("Hồ sơ tiến triển");
  expect(renderToStaticMarkup(twinRoster("school")).match(/Hồ sơ tiến triển/g)).toHaveLength(3);
});

it("opens Student Twin for a removed enrollment and requests by enrollment ID", async () => {
  const fetchMock = vi.fn(() => new Promise<Response>(() => {}));
  vi.stubGlobal("fetch", fetchMock);
  render(twinRoster("school"));
  fireEvent.click(screen.getByText("Đã rời / đã gỡ (2)"));
  const row = within(screen.getByText("Khánh Linh").closest("tr")!);
  fireEvent.click(row.getByRole("button", { name: "Hồ sơ tiến triển" }));
  const panel = await screen.findByRole("dialog", { name: "Hồ sơ tiến triển" });
  expect(within(panel).getByText("Khánh Linh")).toBeTruthy();
  expect(fetchMock).toHaveBeenCalledExactlyOnceWith(
    expect.stringMatching(/\/classrooms\/class\/enrollments\/enroll-removed\/student-twin$/),
    expect.objectContaining({ cache: "no-store" }),
  );
});
