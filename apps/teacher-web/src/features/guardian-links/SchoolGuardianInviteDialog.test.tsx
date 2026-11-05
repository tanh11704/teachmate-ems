// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { SchoolGuardianInviteDialog } from "./SchoolGuardianInviteDialog";
import * as api from "./api";
vi.mock("./api", () => ({ createSchoolGuardianInvitation: vi.fn() }));
const session: LoginSession = {
  accessToken: "test",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "owner", email: "owner@example.test", avatarUrl: "", memberships: [] },
};
beforeEach(() => {
  vi.clearAllMocks();
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});
afterEach(cleanup);
it("submits email with classroom and enrollment and shows delivery without revealing secrets", async () => {
  vi.mocked(api.createSchoolGuardianInvitation).mockResolvedValue({
    invitation: { id: "invitation", expiresAt: "2026-11-05T00:00:00Z" },
    emailDelivered: true,
  });
  render(
    <SchoolGuardianInviteDialog
      session={session}
      tenantId="school"
      classroomId="class"
      enrollmentId="enrollment"
      studentName="Học sinh"
      onClose={vi.fn()}
    />,
  );
  fireEvent.change(screen.getByLabelText("Email phụ huynh"), {
    target: { value: "parent@example.test" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Gửi lời mời" }));
  await screen.findByText(/Đã gửi mã xác nhận riêng/);
  expect(api.createSchoolGuardianInvitation).toHaveBeenCalledWith(
    expect.any(String),
    session,
    "school",
    "class",
    "enrollment",
    "parent@example.test",
  );
  expect(screen.queryByText("Sao chép link")).toBeNull();
});
it("shows SMTP errors and keeps input available for retry", async () => {
  vi.mocked(api.createSchoolGuardianInvitation).mockRejectedValue(
    new Error("Chưa thể gửi email xác nhận."),
  );
  render(
    <SchoolGuardianInviteDialog
      session={session}
      tenantId="school"
      classroomId="class"
      enrollmentId="enrollment"
      studentName={null}
      onClose={vi.fn()}
    />,
  );
  fireEvent.change(screen.getByLabelText("Email phụ huynh"), {
    target: { value: "parent@example.test" },
  });
  fireEvent.click(screen.getByRole("button", { name: "Gửi lời mời" }));
  expect((await screen.findByRole("alert")).textContent).toContain("Chưa thể gửi email");
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "Gửi lời mời" }).hasAttribute("disabled")).toBe(
      false,
    ),
  );
});
