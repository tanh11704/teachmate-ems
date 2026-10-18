import { renderToStaticMarkup } from "react-dom/server";
import { expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { Roster } from "./Roster";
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
