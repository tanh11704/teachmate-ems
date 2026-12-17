// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { PolicyView, StudentConsentView } from "./api";
import * as api from "./api";
import { ConsentStatusCard } from "./ConsentStatusCard";

vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  getStudentConsent: vi.fn(),
  declareStudentAgeGroup: vi.fn(),
  disputeStudentConsent: vi.fn(),
}));

const session: LoginSession = {
  accessToken: "student-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "student-1",
    email: "student@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "student-workspace",
        workspaceName: "Học sinh",
        workspaceType: "PERSONAL",
        roles: ["STUDENT"],
        permissions: ["GUARDIAN_LINK_REQUEST", "OWN_PROGRESS_READ"],
      },
    ],
  },
};

const policy: PolicyView = {
  id: "policy-1",
  jurisdiction: "ZZ-TEST",
  version: 1,
  effectiveFrom: "2026-12-01T00:00:00Z",
  effectiveTo: null,
  ageGroups: [
    { code: "UNDER_16", label: "Dưới 16 tuổi", requiresGuardianConsent: true },
    { code: "AGE_16_PLUS", label: "Từ 16 tuổi trở lên", requiresGuardianConsent: false },
  ],
  purposes: [
    {
      purpose: "CORE_ASSESSMENT",
      basis: "CONSENT",
      consentTtlDays: null,
      retentionNote: "",
    },
  ],
  relationshipAssertion:
    "Tôi xác nhận mình là người giám hộ của học sinh này và đồng ý với từng mục đích đã chọn.",
};

function makeView(overrides: Partial<StudentConsentView> = {}): StudentConsentView {
  return {
    enforcementActive: true,
    policy,
    ageGroupCode: null,
    decisions: [
      {
        eligible: false,
        reason: "AGE_GROUP_UNKNOWN",
        jurisdiction: "ZZ-TEST",
        policyId: "policy-1",
        policyVersion: 1,
        purpose: "CORE_ASSESSMENT",
        effectiveFrom: "2026-12-01T00:00:00Z",
        effectiveTo: null,
        evaluatedAt: "2026-12-10T00:00:00Z",
      },
    ],
    grants: [],
    ...overrides,
  };
}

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

it("hides completely when enforcement is inactive", async () => {
  vi.mocked(api.getStudentConsent).mockResolvedValueOnce(
    makeView({ enforcementActive: false, policy: null, decisions: [] }),
  );
  const { container } = render(<ConsentStatusCard session={session} />);
  await waitFor(() => expect(api.getStudentConsent).toHaveBeenCalledTimes(1));
  expect(container.textContent).toBe("");
});

it("shows error state and retries loading", async () => {
  vi.mocked(api.getStudentConsent)
    .mockRejectedValueOnce(new ApiError(500, { detail: "Không thể tải trạng thái." }))
    .mockResolvedValueOnce(makeView());

  render(<ConsentStatusCard session={session} />);
  expect((await screen.findByRole("alert")).textContent).toContain("Không thể tải trạng thái.");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  await screen.findByRole("heading", { name: "Trạng thái đồng ý xử lý dữ liệu" });
  expect(api.getStudentConsent).toHaveBeenCalledTimes(2);
});

it("renders policy-driven age group radios, saves selection, and lets student dispute active grants", async () => {
  const activeGrant = {
    id: "grant-1",
    studentId: "student-1",
    guardianId: "parent-1",
    guardianLinkId: "link-1",
    policyId: "policy-1",
    jurisdiction: "ZZ-TEST",
    policyVersion: 1,
    purpose: "CORE_ASSESSMENT" as const,
    status: "ACTIVE" as const,
    appliesToCurrentPolicy: true,
    grantedAt: "2026-12-10T02:00:00Z",
    expiresAt: null,
    withdrawnAt: null,
    disputedAt: null,
    guardianEmailVerifiedAt: null,
    relationshipAssertion: null,
  };
  vi.mocked(api.getStudentConsent).mockResolvedValueOnce(
    makeView({
      grants: [activeGrant],
    }),
  );
  vi.mocked(api.declareStudentAgeGroup).mockResolvedValueOnce(
    makeView({
      ageGroupCode: "UNDER_16",
      decisions: [
        {
          eligible: true,
          reason: "CONSENT_VALID",
          jurisdiction: "ZZ-TEST",
          policyId: "policy-1",
          policyVersion: 1,
          purpose: "CORE_ASSESSMENT",
          effectiveFrom: "2026-12-01T00:00:00Z",
          effectiveTo: null,
          evaluatedAt: "2026-12-10T03:00:00Z",
        },
      ],
      grants: [activeGrant],
    }),
  );
  vi.mocked(api.disputeStudentConsent).mockResolvedValueOnce({
    id: "grant-1",
    studentId: "student-1",
    guardianId: "parent-1",
    guardianLinkId: "link-1",
    policyId: "policy-1",
    jurisdiction: "ZZ-TEST",
    policyVersion: 1,
    purpose: "CORE_ASSESSMENT",
    status: "DISPUTED",
    appliesToCurrentPolicy: true,
    grantedAt: "2026-12-10T02:00:00Z",
    expiresAt: null,
    withdrawnAt: null,
    disputedAt: "2026-12-11T00:00:00Z",
    guardianEmailVerifiedAt: null,
    relationshipAssertion: null,
  });
  vi.mocked(api.getStudentConsent).mockResolvedValueOnce(
    makeView({
      ageGroupCode: "UNDER_16",
      decisions: [
        {
          eligible: false,
          reason: "CONSENT_DISPUTED",
          jurisdiction: "ZZ-TEST",
          policyId: "policy-1",
          policyVersion: 1,
          purpose: "CORE_ASSESSMENT",
          effectiveFrom: "2026-12-01T00:00:00Z",
          effectiveTo: null,
          evaluatedAt: "2026-12-11T00:00:00Z",
        },
      ],
      grants: [],
    }),
  );

  render(<ConsentStatusCard session={session} />);
  await screen.findByText("Khu vực ZZ-TEST · Phiên bản 1");
  expect(screen.getByText("Chưa khai báo nhóm tuổi")).toBeTruthy();

  fireEvent.click(screen.getByRole("button", { name: "Lưu nhóm tuổi" }));
  expect((await screen.findByRole("alert")).textContent).toContain("Vui lòng chọn nhóm tuổi");

  fireEvent.click(screen.getByRole("radio", { name: "Dưới 16 tuổi" }));
  fireEvent.click(screen.getByRole("button", { name: "Lưu nhóm tuổi" }));

  await waitFor(() =>
    expect(api.declareStudentAgeGroup).toHaveBeenCalledWith(
      expect.any(String),
      session,
      "student-workspace",
      "policy-1",
      "UNDER_16",
    ),
  );
  await screen.findByText("Đã có đồng ý hợp lệ");

  fireEvent.click(screen.getByRole("button", { name: "Tranh chấp" }));
  const dialog = screen.getByRole("dialog");
  fireEvent.change(within(dialog).getByLabelText("Lý do tranh chấp (bắt buộc)"), {
    target: { value: "Người giám hộ chưa xác nhận" },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Gửi tranh chấp" }));

  await waitFor(() =>
    expect(api.disputeStudentConsent).toHaveBeenCalledWith(
      expect.any(String),
      session,
      "student-workspace",
      "grant-1",
      "Người giám hộ chưa xác nhận",
    ),
  );
  await screen.findByText("Đang tranh chấp");
});
