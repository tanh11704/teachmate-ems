import { renderToStaticMarkup } from "react-dom/server";
import { expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import type { Classroom } from "./api";
import { RosterContent, Roster } from "./Roster";
import { useClassroomRoster } from "./useClassroomRoster";
vi.mock("./useClassroomRoster", () => ({
  useClassroomRoster: vi.fn(() => {
    throw new Error("Closed roster must not mount its data hook");
  }),
}));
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
