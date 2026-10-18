import { renderToStaticMarkup } from "react-dom/server";
import { expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { MyClassrooms } from "./MyClassrooms";
import { useMyClassrooms } from "./useMyClassrooms";
vi.mock("./useMyClassrooms", () => ({ useMyClassrooms: vi.fn() }));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "student", email: "student@example.test", avatarUrl: "", memberships: [] },
};
it.each([
  ["ACTIVE", "2026-12-01T00:00:00Z", true],
  ["ACTIVE", null, false],
  ["WITHDRAWN", "2026-12-01T00:00:00Z", false],
] as const)(
  "distinguishes original join time from active reactivation time (%s, %s)",
  (status, statusChangedAt, showsReturn) => {
    vi.mocked(useMyClassrooms).mockReturnValue({
      data: {
        items: [
          {
            id: "enrollment",
            classroomId: "classroom",
            classroomName: "Toán",
            subject: "Toán",
            classroomStatus: "ACTIVE",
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
      setPage: vi.fn(),
      loading: false,
      busy: "",
      error: "",
      withdraw: vi.fn(),
      refresh: vi.fn(),
    });
    const html = renderToStaticMarkup(<MyClassrooms session={session} revision={0} />);
    expect(html).toContain("Tham gia lần đầu lúc");
    expect(html).toContain("1/9/2026");
    expect(html.includes("Quay lại lúc")).toBe(showsReturn);
    if (showsReturn) expect(html).toContain("1/12/2026");
  },
);
