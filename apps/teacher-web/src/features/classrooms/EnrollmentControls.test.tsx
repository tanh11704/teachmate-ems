import { renderToStaticMarkup } from "react-dom/server";
import { describe, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { RosterContent } from "./Roster";
import { ControlsForm } from "./JoinControls";
import { useClassroomRoster } from "./useClassroomRoster";
import { useJoinSettings } from "./useJoinSettings";
vi.mock("./useClassroomRoster", () => ({ useClassroomRoster: vi.fn() }));
vi.mock("./useJoinSettings", () => ({ useJoinSettings: vi.fn() }));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "teacher",
    email: "teacher@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "workspace",
        workspaceName: "Lớp của tôi",
        workspaceType: "PERSONAL",
        roles: ["TEACHER"],
        permissions: ["CLASSROOM_MANAGE"],
      },
    ],
  },
};
const props = { session, tenantId: "workspace", classroomId: "classroom" };
describe("teacher enrollment controls", () => {
  it("identifies students by display name and offers restoration for removed students", () => {
    vi.mocked(useClassroomRoster).mockReturnValue({
      data: {
        items: [
          {
            id: "enrollment",
            studentDisplayName: "Nguyễn Minh An",
            studentEmail: null,
            status: "REMOVED",
            joinedAt: "2026-10-18T00:00:00Z",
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
      removing: "",
      refresh: vi.fn(),
      nextPage: vi.fn(),
      previousPage: vi.fn(),
      remove: vi.fn(),
      restore: vi.fn(),
    });
    const html = renderToStaticMarkup(<RosterContent {...props} />);
    expect(html).toContain("Nguyễn Minh An");
    expect(html).toContain("Khôi phục vào lớp");
    expect(html).not.toContain("Học sinh 1");
    expect(html).not.toContain("Gỡ khỏi lớp");
  });
  it.each([null, "2000-01-01T00:00:00Z"])(
    "shows whether admission is stopped and the matching action (%s)",
    (expiry) => {
      vi.mocked(useJoinSettings).mockReturnValue({
        settings: {
          classroomId: "classroom",
          joinCode: "ABCD2345",
          capacity: 25,
          joinCodeExpiresAt: expiry,
        },
        busy: false,
        error: "",
        message: "",
        savePolicy: vi.fn(),
        rotate: vi.fn(),
      });
      const html = renderToStaticMarkup(<ControlsForm {...props} onCodeChange={vi.fn()} />);
      expect(html).toContain(expiry ? "Đang dừng nhận học sinh" : "Đang nhận học sinh bằng mã");
      expect(html).toContain(expiry ? "Mở lại" : "Dừng nhận học sinh ngay");
    },
  );
});

it.each([
  ["ACTIVE", "2026-12-01T00:00:00Z", true],
  ["ACTIVE", null, false],
  ["WITHDRAWN", "2026-12-01T00:00:00Z", false],
] as const)(
  "shows masked identity and return time only for reactivated active students (%s, %s)",
  (status, statusChangedAt, showsReturn) => {
    vi.mocked(useClassroomRoster).mockReturnValue({
      data: {
        items: [
          {
            id: "enrollment",
            studentDisplayName: null,
            studentMaskedEmail: "ng***@example.test",
            studentEmail: null,
            status,
            joinedAt: "2026-09-01T00:00:00Z",
            statusChangedAt,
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
      removing: "",
      refresh: vi.fn(),
      nextPage: vi.fn(),
      previousPage: vi.fn(),
      remove: vi.fn(),
      restore: vi.fn(),
    });
    const html = renderToStaticMarkup(<RosterContent {...props} />);
    expect(html).toContain("Chưa cập nhật tên");
    expect(html).toContain("ng***@example.test");
    expect(html).toContain("Tham gia lần đầu lúc");
    expect(html.includes("Quay lại lúc")).toBe(showsReturn);
  },
);
