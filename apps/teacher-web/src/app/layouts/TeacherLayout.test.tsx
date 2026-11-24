import { renderToStaticMarkup } from "react-dom/server";
import { MemoryRouter } from "react-router-dom";
import { beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { TeacherLayout } from "./TeacherLayout";

const mocks = vi.hoisted(() => ({ session: null as LoginSession | null }));
vi.mock("@teachmate/auth/react", async (original) => ({
  ...(await original<typeof import("@teachmate/auth/react")>()),
  useAuthSession: () => (mocks.session ? { session: mocks.session } : null),
  useActiveWorkspace: () =>
    mocks.session
      ? {
          activeWorkspace: {
            workspaceId: "workspace",
            workspaceName: "Cá nhân",
            workspaceType: "PERSONAL",
            roles: ["TEACHER"],
          },
          availableWorkspaces: [],
          selectWorkspace: () => undefined,
        }
      : null,
  AccountAvatarButton: () => null,
}));

beforeEach(() => {
  mocks.session = null;
});

function render() {
  return renderToStaticMarkup(
    <MemoryRouter>
      <TeacherLayout />
    </MemoryRouter>,
  );
}

function sessionWith(permissions: string[]): LoginSession {
  return {
    accessToken: "t",
    expiresAt: "2099-01-01T00:00:00Z",
    user: {
      id: "teacher",
      email: "teacher@example.test",
      avatarUrl: "",
      memberships: [
        {
          workspaceId: "workspace",
          workspaceName: "Cá nhân",
          workspaceType: "PERSONAL",
          roles: ["TEACHER"],
          permissions,
        },
      ],
    },
  };
}

it("renders teacher navigation", () => {
  const html = render();

  expect(html).toContain("Educator");
  expect(html).toContain("Lớp học");
});

it("shows the plan & usage link only with SUBSCRIPTION_READ in the active workspace", () => {
  mocks.session = sessionWith(["CLASSROOM_READ"]);
  expect(render()).not.toContain("Gói &amp; hạn mức");

  mocks.session = sessionWith(["CLASSROOM_READ", "SUBSCRIPTION_READ"]);
  const html = render();
  expect(html).toContain("Gói &amp; hạn mức");
  expect(html).toContain('href="/usage"');
});
