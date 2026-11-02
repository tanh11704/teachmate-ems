import type { LoginSession } from "@teachmate/auth";
import { afterEach, expect, it, vi } from "vitest";
import { curriculumApi } from "./api";

const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const api = curriculumApi("http://localhost:8080", session, "workspace-1");

afterEach(() => vi.unstubAllGlobals());

function stubFetch(status: number, body: unknown) {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(status === 204 ? null : JSON.stringify(body), {
      status,
      headers: { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("crypto", { randomUUID: () => "idempotency-key" });
  return fetchMock;
}

it("lists subjects with only the filters that are set", async () => {
  const fetchMock = stubFetch(200, { success: true, data: [] });

  await api.listSubjects({ q: "Toán", gradeLevel: "", status: "ACTIVE" });

  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/curriculum/subjects?q=To%C3%A1n&status=ACTIVE",
    { headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" } },
  );
});

it.each([
  {
    action: "create subject",
    invoke: () => api.createSubject({ name: "Toán", gradeLevel: "Lớp 10", framework: "" }),
    method: "POST",
    path: "/subjects",
    body: { name: "Toán", gradeLevel: "Lớp 10", framework: "" },
  },
  {
    action: "reorder topics",
    invoke: () => api.reorderTopics("subject-1", null, ["c2", "c1"]),
    method: "PUT",
    path: "/subjects/subject-1/topics/order",
    body: { parentId: null, topicIds: ["c2", "c1"] },
  },
  {
    action: "move concept",
    invoke: () => api.updateConcept("concept-1", { lessonId: "lesson-2" }),
    method: "PATCH",
    path: "/concepts/concept-1",
    body: { lessonId: "lesson-2" },
  },
])("sends a tenant-scoped $action request", async ({ invoke, method, path, body }) => {
  const fetchMock = stubFetch(200, { success: true, data: {} });

  await invoke();

  expect(fetchMock).toHaveBeenCalledWith(`http://localhost:8080/api/v1/curriculum${path}`, {
    method,
    headers: {
      Authorization: "Bearer test-access-token",
      "Content-Type": "application/json",
      ...(method === "POST" ? { "Idempotency-Key": "idempotency-key" } : {}),
      "X-Tenant-Id": "workspace-1",
    },
    body: JSON.stringify(body),
  });
});

it("deletes without a body and surfaces a conflict code", async () => {
  const fetchMock = stubFetch(409, {
    code: "CURRICULUM_HAS_CHILDREN",
    detail: "Chương còn bài học, không thể xóa.",
  });

  await expect(api.deleteTopic("chapter-1")).rejects.toMatchObject({
    status: 409,
    code: "CURRICULUM_HAS_CHILDREN",
  });
  expect(fetchMock.mock.calls[0]?.[1]).not.toHaveProperty("body");
});

it.each(["archive", "restore"] as const)(
  "sends a tenant-scoped concept %s request without a body",
  async (action) => {
    const fetchMock = stubFetch(200, {
      success: true,
      data: { id: "concept-1", status: action === "archive" ? "ARCHIVED" : "ACTIVE" },
    });
    const result = await (action === "archive"
      ? api.archiveConcept("concept-1")
      : api.restoreConcept("concept-1"));
    expect(result.status).toBe(action === "archive" ? "ARCHIVED" : "ACTIVE");
    expect(fetchMock).toHaveBeenCalledWith(
      `http://localhost:8080/api/v1/curriculum/concepts/concept-1/${action}`,
      expect.objectContaining({
        method: "POST",
        headers: expect.objectContaining({
          Authorization: "Bearer test-access-token",
          "X-Tenant-Id": "workspace-1",
          "Idempotency-Key": "idempotency-key",
        }),
      }),
    );
    expect(fetchMock.mock.calls[0]?.[1]).not.toHaveProperty("body");
  },
);
