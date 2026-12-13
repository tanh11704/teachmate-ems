import type { LoginSession } from "@teachmate/auth";
import { afterEach, expect, it, vi } from "vitest";
import { curriculumApi, type CurriculumChangePage } from "./api";

const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2099-01-01T00:00:00Z",
  user: { id: "teacher", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};
const api = curriculumApi("http://localhost:8080", session, "workspace-1");

it("reads prerequisites with cancellation and writes with no response body", async () => {
  const fetchMock = stubFetch(200, { success: true, data: { prerequisites: [], dependents: [] } });
  const controller = new AbortController();
  await expect(api.getPrerequisites("b", controller.signal)).resolves.toEqual({
    prerequisites: [],
    dependents: [],
  });
  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/curriculum/concepts/b/prerequisites",
    {
      headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" },
      signal: controller.signal,
    },
  );
  const write = stubFetch(204, null);
  await api.addPrerequisite("b", "a");
  expect(write.mock.calls[0]?.[1]).toMatchObject({
    method: "POST",
    body: JSON.stringify({ prerequisiteId: "a" }),
  });
  await api.addPrerequisite("b", "p1", "PLATFORM");
  expect(write.mock.calls[1]?.[1]).toMatchObject({
    method: "POST",
    body: JSON.stringify({ prerequisiteId: "p1", source: "PLATFORM" }),
  });
  await api.removePrerequisite("b", "a");
  expect(write.mock.calls[2]?.[0]).toContain("/concepts/b/prerequisites/a");
  expect(write.mock.calls[2]?.[1]).toMatchObject({ method: "DELETE" });
});

afterEach(() => vi.unstubAllGlobals());

function stubFetch(status: number, body: unknown) {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(status === 204 ? null : JSON.stringify(body), {
      status,
      headers: status === 204 ? {} : { "Content-Type": "application/json" },
    }),
  );
  vi.stubGlobal("fetch", fetchMock);
  vi.stubGlobal("crypto", { randomUUID: () => "idempotency-key" });
  return fetchMock;
}

it.each(["subject", "concept"] as const)(
  "reads %s history with pagination, tenant and cancellation",
  async (kind) => {
    const page: CurriculumChangePage = {
      items: [],
      page: 2,
      size: 10,
      totalItems: 0,
      totalPages: 0,
      hasNext: false,
    };
    const fetchMock = stubFetch(200, { success: true, data: page });
    const controller = new AbortController();
    const read = kind === "subject" ? api.listSubjectChanges : api.listConceptChanges;
    await expect(read("node-1", 2, 10, controller.signal)).resolves.toEqual(page);
    expect(fetchMock).toHaveBeenCalledWith(
      `http://localhost:8080/api/v1/curriculum/${kind}s/node-1/changes?page=2&size=10`,
      {
        headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" },
        signal: controller.signal,
      },
    );
  },
);

it("uses the default history page and preserves problem status and code", async () => {
  const fetchMock = stubFetch(404, {
    code: "CURRICULUM_NOT_FOUND",
    detail: "Không tìm thấy kiến thức.",
  });
  await expect(api.listConceptChanges("deleted")).rejects.toMatchObject({
    status: 404,
    code: "CURRICULUM_NOT_FOUND",
  });
  expect(fetchMock.mock.calls[0]?.[0]).toContain("/concepts/deleted/changes?page=0&size=20");
});

it.each([
  ["subjects", () => api.listPlatformSubjects(new AbortController().signal), "/platform/subjects"],
  [
    "tree",
    () => api.getPlatformTree("subject-1", new AbortController().signal),
    "/platform/subjects/subject-1/tree",
  ],
] as const)("reads the published platform %s in the active workspace", async (_, read, path) => {
  const fetchMock = stubFetch(200, { success: true, data: [] });
  await read();
  expect(fetchMock).toHaveBeenCalledWith(`http://localhost:8080/api/v1/curriculum${path}`, {
    headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" },
    signal: expect.any(AbortSignal),
  });
});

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

it("restores a subject with the bound session and workspace", async () => {
  const fetchMock = stubFetch(200, { success: true, data: { id: "subject-1", status: "ACTIVE" } });
  await expect(api.restoreSubject("subject-1")).resolves.toEqual({
    id: "subject-1",
    status: "ACTIVE",
  });
  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/curriculum/subjects/subject-1/restore",
    {
      method: "POST",
      headers: {
        Authorization: "Bearer test-access-token",
        "X-Tenant-Id": "workspace-1",
        "Content-Type": "application/json",
        "Idempotency-Key": "idempotency-key",
      },
    },
  );
});
