import { afterEach, describe, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { ApiError } from "@teachmate/api-client";
import { assessmentApi, fromVietnamTime, toVietnamTime, type AssessmentPolicy } from "./api";

const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2026-10-17T01:00:00Z",
  user: { id: "test-teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const policy: AssessmentPolicy = {
  durationSeconds: 3600,
  maxAttempts: 2,
  feedbackReleaseMode: "AFTER_WINDOW_CLOSE",
  feedbackDetailLevel: "SCORE_AND_CORRECTNESS",
  shuffleQuestions: true,
  shuffleAnswers: false,
  opensAt: "2026-10-17T01:00:00Z",
  closesAt: "2026-10-17T03:00:00Z",
  reconnectGraceSeconds: 60,
  repetition: {
    mode: "MIXED",
    unseenPercent: 70,
    minReuseIntervalDays: 0,
    maxExposuresPerStudent: 3,
  },
};
afterEach(() => vi.unstubAllGlobals());
describe("assessment policy API", () => {
  it("uses the fixed display timezone across UTC date boundaries", () => {
    expect(fromVietnamTime("2026-10-17T01:30")).toBe("2026-10-16T18:30:00.000Z");
    expect(toVietnamTime("2026-10-16T18:30:00Z")).toBe("2026-10-17T01:30");
    expect(toVietnamTime("2026-10-16T18:30:45Z")).toBe("2026-10-17T01:30");
  });
  it("sends an identical versioned PUT on retries with server context headers", async () => {
    const fetchMock = vi.fn().mockImplementation(() =>
      Promise.resolve(
        new Response(JSON.stringify({ success: true, data: { policySnapshot: { version: 2 } } }), {
          status: 200,
          headers: { "Content-Type": "application/json" },
        }),
      ),
    );
    vi.stubGlobal("fetch", fetchMock);
    const api = assessmentApi("https://api.example.test", session, "test-workspace");
    await api.configure("test-assessment", "Đề Toán", "QUIZ", 1, policy);
    await api.configure("test-assessment", "Đề Toán", "QUIZ", 1, policy);
    expect(fetchMock.mock.calls[0]).toEqual(fetchMock.mock.calls[1]);
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.example.test/api/v1/assessments/test-assessment",
      expect.objectContaining({
        method: "PUT",
        headers: expect.objectContaining({
          Authorization: "Bearer test-access-token",
          "X-Tenant-Id": "test-workspace",
        }),
        body: JSON.stringify({ title: "Đề Toán", type: "QUIZ", expectedVersion: 1, policy }),
      }),
    );
  });
  it("preserves backend field validation for the editor", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue(
        new Response(
          JSON.stringify({
            code: "INVALID_ASSESSMENT_POLICY",
            detail: "Giờ kết thúc phải sau giờ bắt đầu.",
            errors: [
              {
                field: "/closesAt",
                code: "INVALID_VALUE",
                message: "Giờ kết thúc phải sau giờ bắt đầu.",
              },
            ],
          }),
          { status: 422, headers: { "Content-Type": "application/problem+json" } },
        ),
      ),
    );
    const failure = await assessmentApi("https://api.example.test", session, "test-workspace")
      .configure("test-assessment", "Đề", "QUIZ", 0, policy)
      .catch((reason: unknown) => reason);
    expect(failure).toBeInstanceOf(ApiError);
    expect((failure as ApiError).fieldErrors[0].field).toBe("/closesAt");
  });
  it("requests the next page with an encoded cursor", async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValue(
        new Response(
          JSON.stringify({ success: true, data: { items: [], nextCursor: null, hasMore: false } }),
          { headers: { "Content-Type": "application/json" } },
        ),
      );
    vi.stubGlobal("fetch", fetchMock);
    await assessmentApi("https://api.example.test", session, "test-workspace").list("a+b/c");
    expect(fetchMock.mock.calls[0][0]).toBe(
      "https://api.example.test/api/v1/assessments?cursor=a%2Bb%2Fc",
    );
  });
  it("previews without client timestamps or attempt facts", async () => {
    const fetchMock = vi.fn().mockResolvedValue(
      new Response(JSON.stringify({ success: true, data: { canStartNow: false } }), {
        headers: { "Content-Type": "application/json" },
      }),
    );
    vi.stubGlobal("fetch", fetchMock);
    await assessmentApi("https://api.example.test", session, "test-workspace").preview(policy);
    expect(fetchMock).toHaveBeenCalledWith(
      "https://api.example.test/api/v1/assessments/policy-previews",
      expect.objectContaining({ method: "POST", body: JSON.stringify(policy) }),
    );
  });
});

describe("assessment items API", () => {
  it("loads and replaces an ordered list with tenant and version", async () => {
    const fetchMock = vi.fn().mockImplementation(() =>
      Promise.resolve(
        new Response(JSON.stringify({ success: true, data: { items: [] } }), {
          headers: { "Content-Type": "application/json" },
        }),
      ),
    );
    vi.stubGlobal("fetch", fetchMock);
    const api = assessmentApi("https://api.example.test", session, "test-workspace");
    await api.items("assessment-a");
    const items = [
      { questionId: "b", questionVersion: 2, points: 1.25 },
      { questionId: "a", questionVersion: 1, points: 2 },
    ];
    await api.saveItems("assessment-a", 3, items);
    expect(fetchMock.mock.calls[0]).toEqual([
      "https://api.example.test/api/v1/assessments/assessment-a/items",
      expect.objectContaining({
        headers: expect.objectContaining({ "X-Tenant-Id": "test-workspace" }),
      }),
    ]);
    expect(fetchMock.mock.calls[1]).toEqual([
      "https://api.example.test/api/v1/assessments/assessment-a/items",
      expect.objectContaining({
        method: "PUT",
        headers: expect.objectContaining({ "X-Tenant-Id": "test-workspace" }),
        body: JSON.stringify({ expectedItemsVersion: 3, items }),
      }),
    ]);
  });
});

it("uses tenant-scoped blueprint GET and versioned PUT generation without an idempotency header", async () => {
  const fetchMock = vi.fn().mockImplementation(() =>
    Promise.resolve(
      new Response(JSON.stringify({ success: true, data: {} }), {
        status: 200,
        headers: { "Content-Type": "application/json" },
      }),
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const api = assessmentApi("https://api.example.test", session, "workspace");
  const cells = [{ conceptId: "concept", cognitiveLevel: "NHAN_BIET" as const, questionCount: 2 }];
  await api.blueprint("assessment");
  await api.saveBlueprint("assessment", 1, 1.25, cells);
  await api.generate("assessment", "generation", {
    blueprintVersion: 2,
    expectedItemsVersion: 3,
    seed: 42,
  });
  expect(fetchMock.mock.calls[0][0]).toBe(
    "https://api.example.test/api/v1/assessments/assessment/blueprint",
  );
  expect(fetchMock.mock.calls[1][1]).toMatchObject({
    method: "PUT",
    headers: { "X-Tenant-Id": "workspace" },
    body: JSON.stringify({ expectedBlueprintVersion: 1, pointsPerItem: 1.25, cells }),
  });
  expect(fetchMock.mock.calls[2][0]).toBe(
    "https://api.example.test/api/v1/assessments/assessment/blueprint-generations/generation",
  );
  expect(fetchMock.mock.calls[2][1]).toMatchObject({
    method: "PUT",
    body: JSON.stringify({ blueprintVersion: 2, expectedItemsVersion: 3, seed: 42 }),
  });
  expect(fetchMock.mock.calls[2][1].headers).not.toHaveProperty("Idempotency-Key");
});

describe("assessment publication API", () => {
  it("uses tenant headers and versioned PUT without changing the caller UUID", async () => {
    const fetchMock = vi.fn().mockImplementation(() =>
      Promise.resolve(
        new Response(JSON.stringify({ success: true, data: {} }), {
          headers: { "Content-Type": "application/json" },
        }),
      ),
    );
    vi.stubGlobal("fetch", fetchMock);
    const api = assessmentApi("https://api.example.test", session, "workspace");
    await api.get("assessment");
    await api.readiness("assessment");
    await api.publish("assessment", "publication", {
      expectedPolicyVersion: 2,
      expectedItemsVersion: 3,
    });
    await api.publication("assessment", "publication");
    expect(fetchMock.mock.calls.map((c) => c[0])).toEqual([
      "https://api.example.test/api/v1/assessments/assessment",
      "https://api.example.test/api/v1/assessments/assessment/publication-readiness",
      "https://api.example.test/api/v1/assessments/assessment/publications/publication",
      "https://api.example.test/api/v1/assessments/assessment/publications/publication",
    ]);
    expect(fetchMock.mock.calls[2][1]).toMatchObject({
      method: "PUT",
      headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace" },
      body: JSON.stringify({ expectedPolicyVersion: 2, expectedItemsVersion: 3 }),
    });
  });
});
