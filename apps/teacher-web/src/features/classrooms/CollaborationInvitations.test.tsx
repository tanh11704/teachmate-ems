// @vitest-environment jsdom
import { act } from "react";
import { createRoot, type Root } from "react-dom/client";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import type { CollaborationInvitation } from "./api";
import { CollaborationInvitations } from "./CollaborationInvitations";

const mocks = vi.hoisted(() => ({ inbox: vi.fn(), accept: vi.fn(), decline: vi.fn() }));
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  listCollaborationInvitations: mocks.inbox,
  acceptCollaborationInvitation: mocks.accept,
  declineCollaborationInvitation: mocks.decline,
}));

const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const invitation: CollaborationInvitation = {
  id: "grant-1",
  classroomId: "classroom",
  classroomName: "Toán 12A",
  subject: "Toán",
  role: "CO_TEACHER",
  invitedByDisplayName: "Cô Lan",
  invitedAt: "2026-11-25T00:00:00Z",
  expiresAt: "2026-12-02T00:00:00Z",
};
const page = (items: CollaborationInvitation[]) => ({
  items,
  page: 0,
  size: 20,
  totalItems: items.length,
  totalPages: items.length ? 1 : 0,
  hasNext: false,
});
let container: HTMLDivElement;
let root: Root;
const onAccepted = vi.fn();

beforeEach(() => {
  vi.clearAllMocks();
  vi.stubGlobal("IS_REACT_ACT_ENVIRONMENT", true);
  mocks.inbox.mockResolvedValue(
    page([
      invitation,
      { ...invitation, id: "grant-2", classroomName: "Lý 11B", role: "ASSISTANT" },
    ]),
  );
  container = document.createElement("div");
  document.body.append(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
  vi.unstubAllGlobals();
});

async function render() {
  await act(async () =>
    root.render(
      <CollaborationInvitations session={session} tenantId="workspace" onAccepted={onAccepted} />,
    ),
  );
}
function buttonsOf(name: string) {
  const article = container.querySelector(`[aria-label="Lời mời lớp ${name}"]`)!;
  expect(article).toBeTruthy();
  return [...article.querySelectorAll("button")];
}

it("renders nothing while loading or when there is no invitation", async () => {
  let resolve: (value: unknown) => void = () => {};
  mocks.inbox.mockReturnValueOnce(
    new Promise((done) => {
      resolve = done;
    }),
  );
  await render();
  expect(container.querySelector("section")).toBeNull();
  await act(async () => resolve(page([])));
  expect(container.querySelector("section")).toBeNull();
  expect(container.textContent).toBe("");
});

it("accepts with a pending label, reloads the class list and announces the new role", async () => {
  let resolveAccept: (value: unknown) => void = () => {};
  mocks.accept.mockReturnValue(
    new Promise((done) => {
      resolveAccept = done;
    }),
  );
  await render();
  expect(mocks.inbox).toHaveBeenCalledWith(expect.any(String), session, "workspace");
  expect(container.textContent).toContain("Lời mời cộng tác lớp");
  expect(container.textContent).toContain("Mời bởi Cô Lan");
  const [accept, decline] = buttonsOf("Toán 12A");
  await act(async () => accept.click());
  expect(mocks.accept).toHaveBeenCalledWith(expect.any(String), session, "workspace", "grant-1");
  expect(accept.textContent).toBe("Đang chấp nhận…");
  expect(accept.disabled).toBe(true);
  expect(decline.disabled).toBe(true);
  expect(buttonsOf("Lý 11B")[0].disabled).toBe(true);
  await act(async () => resolveAccept({}));
  expect(onAccepted).toHaveBeenCalledOnce();
  expect(container.querySelector('[role="status"]')!.textContent).toBe(
    "Bạn đã tham gia lớp Toán 12A với vai trò đồng giáo viên.",
  );
  expect(container.querySelector('[aria-label="Lời mời lớp Toán 12A"]')).toBeNull();
});

it("declines without reloading classes and hides the card when the inbox becomes empty", async () => {
  mocks.inbox.mockResolvedValue(page([invitation]));
  mocks.decline.mockResolvedValue({});
  await render();
  await act(async () => buttonsOf("Toán 12A")[1].click());
  expect(mocks.decline).toHaveBeenCalledWith(expect.any(String), session, "workspace", "grant-1");
  expect(onAccepted).not.toHaveBeenCalled();
  expect(container.querySelector("section")).toBeNull();
});

it("shows the backend reason when the invitation has expired", async () => {
  mocks.accept.mockRejectedValue(
    new ApiError(409, {
      code: "CLASSROOM_COLLABORATION_EXPIRED",
      detail: "Lời mời cộng tác đã hết hạn. Vui lòng liên hệ chủ lớp để được mời lại.",
    }),
  );
  await render();
  await act(async () => buttonsOf("Toán 12A")[0].click());
  expect(container.querySelector('[role="alert"]')!.textContent).toBe(
    "Lời mời cộng tác đã hết hạn. Vui lòng liên hệ chủ lớp để được mời lại.",
  );
  expect(onAccepted).not.toHaveBeenCalled();
  expect(buttonsOf("Toán 12A")[0].disabled).toBe(false);
});
