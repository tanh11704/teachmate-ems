// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { ApiError } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import type { ChildConsentView, GrantView, PolicyView } from "./api";
import * as api from "./api";
import { ChildConsentPage } from "./ChildConsentPage";

vi.mock("./api", async (original) => ({
  ...(await original<typeof import("./api")>()),
  getChildConsent: vi.fn(),
  grantGuardianConsent: vi.fn(),
  withdrawGuardianConsent: vi.fn(),
  disputeGuardianConsent: vi.fn(),
}));

const mocks = vi.hoisted(() => ({ useAuthSession: vi.fn() }));
vi.mock("@teachmate/auth/react", () => ({ useAuthSession: mocks.useAuthSession }));

const session: LoginSession = {
  accessToken: "test-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: {
    id: "parent-1",
    email: "parent@example.test",
    avatarUrl: "",
    memberships: [
      {
        workspaceId: "parent-workspace",
        workspaceName: "Gia đình",
        workspaceType: "PERSONAL",
        roles: ["PARENT"],
        permissions: ["CHILD_PROGRESS_READ", "CHILD_CONSENT_MANAGE"],
      },
    ],
  },
};

const policy: PolicyView = {
  id: "policy-1",
  jurisdiction: "ZZ-TEST",
  version: 2,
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
      consentTtlDays: 365,
      retentionNote: "Lưu giữ theo năm học.",
    },
    {
      purpose: "LEARNING_ANALYTICS",
      basis: "INDEPENDENT_BASIS_APPROVED",
      consentTtlDays: null,
      retentionNote: "Tổng hợp theo lớp học.",
    },
    {
      purpose: "RESEARCH",
      basis: "CONSENT",
      consentTtlDays: 180,
      retentionNote: "Chỉ dùng khi được chọn riêng.",
    },
  ],
  relationshipAssertion:
    "Tôi xác nhận mình là người giám hộ của học sinh này và đồng ý với từng mục đích đã chọn.",
};

const activeCoreGrant: GrantView = {
  id: "grant-core",
  studentId: "student-1",
  guardianId: "parent-1",
  guardianLinkId: "link-1",
  policyId: "policy-1",
  jurisdiction: "ZZ-TEST",
  policyVersion: 2,
  purpose: "CORE_ASSESSMENT",
  status: "ACTIVE",
  appliesToCurrentPolicy: true,
  grantedAt: "2026-12-10T02:00:00Z",
  expiresAt: "2027-12-10T02:00:00Z",
  withdrawnAt: null,
  disputedAt: null,
  guardianEmailVerifiedAt: "2026-12-01T00:00:00Z",
  relationshipAssertion: policy.relationshipAssertion,
};

function makeView(overrides: Partial<ChildConsentView> = {}): ChildConsentView {
  return {
    studentId: "student-1",
    studentDisplayName: "Nguyễn Minh An",
    enforcementActive: true,
    policy,
    grants: [],
    ...overrides,
  };
}

function renderPage(studentId = "student-1") {
  return render(
    <MemoryRouter initialEntries={[`/children/${studentId}/consent`]}>
      <Routes>
        <Route path="/" element={<h1>Con đã liên kết</h1>} />
        <Route path="/children/:studentId/consent" element={<ChildConsentPage />} />
      </Routes>
    </MemoryRouter>,
  );
}

beforeEach(() => {
  vi.clearAllMocks();
  mocks.useAuthSession.mockReturnValue({ session });
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    this.open = false;
  };
});

afterEach(cleanup);

it("shows loading state then empty state when no policy is published", async () => {
  let resolve!: (value: ChildConsentView) => void;
  vi.mocked(api.getChildConsent).mockReturnValueOnce(
    new Promise((res) => {
      resolve = res;
    }),
  );

  renderPage();
  const loading = screen.getByRole("status");
  expect(loading.getAttribute("aria-busy")).toBe("true");
  expect(loading.textContent).toContain("Đang tải thông tin đồng ý");

  resolve(makeView({ policy: null }));
  await screen.findByText("Chính sách chưa được công bố");
  expect(screen.getByText("Nguyễn Minh An")).toBeTruthy();
});

it("shows error state and retries loading", async () => {
  vi.mocked(api.getChildConsent)
    .mockRejectedValueOnce(new ApiError(500, { detail: "Lỗi máy chủ tạm thời." }))
    .mockResolvedValueOnce(makeView());

  renderPage();
  expect((await screen.findByRole("alert")).textContent).toContain("Lỗi máy chủ tạm thời.");
  fireEvent.click(screen.getByRole("button", { name: "Thử lại" }));
  await screen.findByText("Khu vực ZZ-TEST · Phiên bản 2");
  expect(api.getChildConsent).toHaveBeenCalledTimes(2);
});

it("shows permission denied / 404 when student is inaccessible or permission is missing", async () => {
  vi.mocked(api.getChildConsent).mockRejectedValueOnce(new ApiError(404, {}));
  renderPage();
  await screen.findByRole("heading", { name: "Không tìm thấy học sinh hoặc bạn không có quyền" });

  cleanup();
  mocks.useAuthSession.mockReturnValue({
    session: {
      ...session,
      user: {
        ...session.user,
        memberships: [
          {
            workspaceId: "parent-workspace",
            workspaceName: "Gia đình",
            workspaceType: "PERSONAL",
            roles: ["PARENT"],
            permissions: ["CHILD_PROGRESS_READ"],
          },
        ],
      },
    },
  });
  renderPage();
  expect(
    screen.getByRole("heading", { name: "Không tìm thấy học sinh hoặc bạn không có quyền" }),
  ).toBeTruthy();
  expect(api.getChildConsent).toHaveBeenCalledTimes(1);
});

it("keeps optional secondary purposes unchecked by default, validates, and submits via keyboard", async () => {
  vi.mocked(api.getChildConsent)
    .mockResolvedValueOnce(makeView())
    .mockResolvedValueOnce(makeView({ grants: [activeCoreGrant] }));

  let resolveGrant!: (value: GrantView[]) => void;
  vi.mocked(api.grantGuardianConsent).mockReturnValueOnce(
    new Promise((res) => {
      resolveGrant = res;
    }),
  );

  renderPage();
  await screen.findByRole("group", { name: "Mục đích bổ sung (tùy chọn)" });

  const coreCheckbox = screen.getByRole<HTMLInputElement>("checkbox", {
    name: /Làm bài kiểm tra và luyện tập/,
  });
  const researchCheckbox = screen.getByRole<HTMLInputElement>("checkbox", {
    name: /Nghiên cứu cải tiến giáo dục/,
  });
  const assertionCheckbox = screen.getByRole<HTMLInputElement>("checkbox", {
    name: policy.relationshipAssertion,
  });

  expect(coreCheckbox.checked).toBe(false);
  expect(researchCheckbox.checked).toBe(false);
  expect(assertionCheckbox.checked).toBe(false);

  const form = coreCheckbox.closest("form")!;
  fireEvent.submit(form);
  expect((await screen.findByRole("alert")).textContent).toContain(
    "Vui lòng chọn ít nhất một mục đích",
  );

  fireEvent.click(coreCheckbox);
  fireEvent.submit(form);
  expect((await screen.findByRole("alert")).textContent).toContain("xác nhận quan hệ giám hộ");

  fireEvent.click(assertionCheckbox);
  fireEvent.submit(form);

  const pendingButton = await screen.findByRole<HTMLButtonElement>("button", {
    name: "Đang xác nhận…",
  });
  expect(pendingButton.disabled).toBe(true);
  expect(api.grantGuardianConsent).toHaveBeenCalledWith(
    expect.any(String),
    session,
    "parent-workspace",
    "student-1",
    {
      policyId: "policy-1",
      purposes: ["CORE_ASSESSMENT"],
      relationshipAssertion: true,
    },
    expect.any(String),
  );

  resolveGrant([activeCoreGrant]);
  expect((await screen.findByRole("status")).textContent).toContain("Đã lưu xác nhận đồng ý");
});

it("supports withdraw and dispute dialogs with reason validation", async () => {
  vi.mocked(api.getChildConsent)
    .mockResolvedValueOnce(makeView({ grants: [activeCoreGrant] }))
    .mockResolvedValueOnce(
      makeView({
        grants: [{ ...activeCoreGrant, status: "WITHDRAWN", withdrawnAt: "2026-12-11T00:00:00Z" }],
      }),
    )
    .mockResolvedValueOnce(makeView({ grants: [activeCoreGrant] }))
    .mockResolvedValueOnce(
      makeView({
        grants: [{ ...activeCoreGrant, status: "DISPUTED", disputedAt: "2026-12-11T01:00:00Z" }],
      }),
    );

  vi.mocked(api.withdrawGuardianConsent).mockResolvedValueOnce({
    ...activeCoreGrant,
    status: "WITHDRAWN",
  });
  vi.mocked(api.disputeGuardianConsent).mockResolvedValueOnce({
    ...activeCoreGrant,
    status: "DISPUTED",
  });

  renderPage();
  const card = (
    await screen.findByRole("heading", { name: "Làm bài kiểm tra và luyện tập" })
  ).closest("article")!;
  fireEvent.click(within(card).getByRole("button", { name: "Thu hồi" }));

  const dialog = screen.getByRole("dialog");
  fireEvent.change(within(dialog).getByLabelText("Lý do thu hồi (không bắt buộc)"), {
    target: { value: "Tạm dừng tham gia" },
  });
  fireEvent.click(within(dialog).getByRole("button", { name: "Xác nhận thu hồi" }));

  await waitFor(() =>
    expect(api.withdrawGuardianConsent).toHaveBeenCalledWith(
      expect.any(String),
      session,
      "parent-workspace",
      "grant-core",
      "Tạm dừng tham gia",
    ),
  );
  await screen.findByText("Đã thu hồi đồng ý xử lý dữ liệu.");
  await waitFor(() =>
    expect(
      within(
        screen.getByRole("heading", { name: "Làm bài kiểm tra và luyện tập" }).closest("article")!,
      ).getByText("Đã thu hồi"),
    ).toBeTruthy(),
  );

  // Re-render for dispute test
  cleanup();
  renderPage();
  const activeCard = (
    await screen.findByRole("heading", { name: "Làm bài kiểm tra và luyện tập" })
  ).closest("article")!;
  fireEvent.click(within(activeCard).getByRole("button", { name: "Tranh chấp" }));

  const disputeDialog = screen.getByRole("dialog");
  fireEvent.click(within(disputeDialog).getByRole("button", { name: "Gửi tranh chấp" }));
  expect(within(disputeDialog).getByRole("alert").textContent).toContain(
    "Vui lòng nhập lý do tranh chấp",
  );

  fireEvent.change(within(disputeDialog).getByLabelText("Lý do tranh chấp (bắt buộc)"), {
    target: { value: "Phát hiện xác nhận nhầm" },
  });
  fireEvent.click(within(disputeDialog).getByRole("button", { name: "Gửi tranh chấp" }));

  await waitFor(() =>
    expect(api.disputeGuardianConsent).toHaveBeenCalledWith(
      expect.any(String),
      session,
      "parent-workspace",
      "grant-core",
      "Phát hiện xác nhận nhầm",
    ),
  );
  await screen.findByText(/Đã ghi nhận tranh chấp/);
  await waitFor(() =>
    expect(
      within(
        screen.getByRole("heading", { name: "Làm bài kiểm tra và luyện tập" }).closest("article")!,
      ).getByText("Đang tranh chấp"),
    ).toBeTruthy(),
  );
});
