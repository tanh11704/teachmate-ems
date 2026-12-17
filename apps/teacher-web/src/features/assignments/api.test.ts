import { afterEach, describe, expect, it, vi } from "vitest";
import type { LoginSession } from "@teachmate/auth";
import { assignmentApi, type AssignAssessmentRequest } from "./api";

const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "test-teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const ok = (data: unknown) =>
  Promise.resolve(
    new Response(JSON.stringify({ success: true, data }), {
      status: 200,
      headers: { "Content-Type": "application/json" },
    }),
  );
afterEach(() => vi.unstubAllGlobals());

describe("assignment API", () => {
  it("PUTs an idempotent assignment with tenant headers and ISO UTC times", async () => {
    const fetchMock = vi.fn().mockImplementation(() => ok({ id: "assignment-a" }));
    vi.stubGlobal("fetch", fetchMock);
    const body: AssignAssessmentRequest = {
      publicationId: "publication-a",
      classroomId: "classroom-a",
      targetType: "STUDENTS",
      enrollmentIds: ["enrollment-a"],
      opensAt: "2026-11-26T01:00:00.000Z",
      closesAt: "2026-11-26T03:00:00.000Z",
      kind: "STANDARD",
    };
    const api = assignmentApi("https://api.example.test", session, "workspace-a");
    await api.assign("assessment-a", "assignment-a", body);
    await api.assign("assessment-a", "assignment-a", body);
    expect(fetchMock.mock.calls[0]).toEqual(fetchMock.mock.calls[1]);
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe(
      "https://api.example.test/api/v1/assessments/assessment-a/assignments/assignment-a",
    );
    expect(init.method).toBe("PUT");
    expect(init.headers).toMatchObject({
      Authorization: "Bearer test-access-token",
      "X-Tenant-Id": "workspace-a",
    });
    const sent = JSON.parse(String(init.body));
    expect(sent.opensAt).toMatch(/Z$/);
    expect(sent).not.toHaveProperty("studentIds");
  });

  it("reads the list and one assignment", async () => {
    const fetchMock = vi.fn().mockImplementation(() => ok([]));
    vi.stubGlobal("fetch", fetchMock);
    const api = assignmentApi("https://api.example.test", session, "workspace-a");
    await api.list("assessment-a");
    await api.get("assessment-a", "assignment-a");
    expect(fetchMock.mock.calls.map((c) => c[0])).toEqual([
      "https://api.example.test/api/v1/assessments/assessment-a/assignments",
      "https://api.example.test/api/v1/assessments/assessment-a/assignments/assignment-a",
    ]);
    expect((fetchMock.mock.calls[0]![1] as RequestInit).method ?? "GET").toBe("GET");
  });

  it("reads diagnostic scope with encoded identifiers and tenant headers", async () => {
    const payload = { assignmentId: "assignment#b", concepts: [], uncoveredConceptIds: [] };
    const fetchMock = vi.fn().mockImplementation(() => ok(payload));
    vi.stubGlobal("fetch", fetchMock);
    const api = assignmentApi("https://api.example.test", session, "workspace-a");
    const signal = new AbortController().signal;

    await expect(api.diagnosticScope("assessment/a", "assignment#b", signal)).resolves.toEqual(
      payload,
    );
    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe(
      "https://api.example.test/api/v1/assessments/assessment%2Fa/assignments/assignment%23b/diagnostic-scope",
    );
    expect(init.method ?? "GET").toBe("GET");
    expect(init.signal).toBe(signal);
    expect(init.headers).toMatchObject({
      Authorization: "Bearer test-access-token",
      "X-Tenant-Id": "workspace-a",
    });
  });
});
