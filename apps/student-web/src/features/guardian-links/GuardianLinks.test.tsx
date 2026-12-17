// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { GuardianLinksContent } from "./GuardianLinks";
import * as api from "./api";
import * as consentApi from "../guardian-consent/api";
vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  listGuardianLinks: vi.fn(),
  createGuardianInvitation: vi.fn(),
  revokeGuardianInvitation: vi.fn(),
  revokeGuardianLink: vi.fn(),
}));
vi.mock("../guardian-consent/api", async (original) => ({
  ...(await original<typeof import("../guardian-consent/api")>()),
  getStudentConsent: vi.fn(),
}));
const session: LoginSession = {
  accessToken: "test-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "student",
    email: "student@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "student-workspace",
        workspaceName: "Student",
        workspaceType: "PERSONAL",
        roles: ["STUDENT"],
        permissions: ["GUARDIAN_LINK_REQUEST"],
      },
    ],
  },
};
beforeEach(() => {
  vi.clearAllMocks();
  vi.mocked(api.listGuardianLinks).mockResolvedValue({ invitations: [], links: [] });
  vi.mocked(consentApi.getStudentConsent).mockResolvedValue({
    enforcementActive: false,
    policy: null,
    ageGroupCode: null,
    decisions: [],
    grants: [],
  });
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});
afterEach(cleanup);
it("validates email and shows SMTP delivery confirmation without a code or copy-link", async () => {
  vi.mocked(api.createGuardianInvitation).mockResolvedValue({
    emailDelivered: true,
    invitation: {
      id: "invitation",
      parentEmail: "parent@example.test",
      status: "PENDING",
      expiresAt: "2026-11-05T00:00:00Z",
    },
  });
  render(<GuardianLinksContent session={session} />);
  await screen.findByText("Chưa có lời mời liên kết.");
  const email = screen.getByLabelText("Email phụ huynh") as HTMLInputElement;
  fireEvent.change(email, { target: { value: "invalid" } });
  expect(email.checkValidity()).toBe(false);
  fireEvent.change(email, { target: { value: "parent@example.test" } });
  fireEvent.click(screen.getByRole("button", { name: "Gửi lời mời" }));
  await screen.findByText(/Đã gửi mã xác nhận riêng/);
  expect(api.createGuardianInvitation).toHaveBeenCalledWith(
    expect.any(String),
    session,
    "student-workspace",
    "parent@example.test",
  );
  expect(screen.queryByText("Sao chép link")).toBeNull();
});
it("revokes pending invitations and confirms active-link revocation", async () => {
  vi.mocked(api.listGuardianLinks).mockResolvedValue({
    invitations: [
      {
        id: "invite",
        parentEmail: "parent@example.test",
        status: "PENDING",
        expiresAt: "2026-11-05T00:00:00Z",
      },
    ],
    links: [
      {
        linkId: "link",
        counterpartDisplayName: "Phụ huynh",
        status: "ACTIVE",
        linkedAt: "2026-10-28T00:00:00Z",
        revokedAt: null,
        revokedByRole: null,
        reason: null,
      },
    ],
  });
  vi.mocked(api.revokeGuardianInvitation).mockResolvedValue({});
  vi.mocked(api.revokeGuardianLink).mockResolvedValue({});
  render(<GuardianLinksContent session={session} />);
  await screen.findByText("parent@example.test");
  fireEvent.click(screen.getByRole("button", { name: "Thu hồi" }));
  await waitFor(() => expect(api.revokeGuardianInvitation).toHaveBeenCalled());
  await screen.findByText("Phụ huynh");
  fireEvent.click(screen.getByRole("button", { name: "Hủy liên kết" }));
  fireEvent.click(screen.getAllByRole("button", { name: "Hủy liên kết" }).at(-1)!);
  await waitFor(() =>
    expect(api.revokeGuardianLink).toHaveBeenCalledWith(
      expect.any(String),
      session,
      "student-workspace",
      "link",
      "",
    ),
  );
});
it("shows permission denied without fetching", () => {
  render(
    <GuardianLinksContent session={{ ...session, user: { ...session.user, memberships: [] } }} />,
  );
  expect(screen.getByText(/không có quyền/)).toBeTruthy();
  expect(api.listGuardianLinks).not.toHaveBeenCalled();
});
