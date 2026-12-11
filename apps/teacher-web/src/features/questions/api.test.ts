import type { LoginSession } from "@teachmate/auth";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  extractQuestions,
  getQuestionImport,
  getImportConceptSuggestions,
  generateImportConceptSuggestions,
  confirmImportConceptSuggestions,
  reviewImportCandidateConcepts,
  verifyImportedQuestion,
  downloadImportSource,
  importFields,
  createQuestion,
  transitionQuestionLifecycle,
  deleteQuestion,
  getQuestionAudit,
  getQuestion,
  getQuestionRevision,
  loadQuestionImage,
  searchQuestions,
  updateQuestion,
  uploadQuestionImage,
  type Question,
} from "./api";

const session: LoginSession = {
  accessToken: "test-access-token",
  expiresAt: "2026-09-26T08:00:00Z",
  user: { id: "author-1", email: "teacher@example.test", avatarUrl: "", memberships: [] },
};

const input = {
  content: "Đạo hàm của x² là gì?",
  type: "MULTIPLE_CHOICE" as const,
  answerItems: [
    { itemKey: "A" as const, content: "2x", correct: true },
    { itemKey: "B" as const, content: "x", correct: false },
    { itemKey: "C" as const, content: "x²", correct: false },
    { itemKey: "D" as const, content: "2", correct: false },
  ],
  shortAnswer: null,
  shortAnswerMaxLength: null,
  gradingGuide: null,
  subject: "Toán",
  expectedTimeSeconds: 45,
  cognitiveLevel: "VAN_DUNG" as const,
  visibility: "PRIVATE" as const,
  source: "Đề minh họa",
  sourceDocument: "Tài liệu minh họa",
  sourceVersion: "2026.1",
  sourceExam: "Đề thi 2026",
  importBatch: "batch-2026-01",
  sourcePage: 12,
  concepts: ["Đạo hàm"],
};

const question: Question = {
  lifecycle: "READY",
  id: "question-1",
  workspaceId: "workspace-1",
  authorId: "author-1",
  authorEmail: "teacher@example.test",
  ...input,
  quality: "INSUFFICIENT_DATA",
  exposure: "UNUSED",
  version: 1,
  statistics: {
    sampleSize: 0,
    correctCount: 0,
    correctRate: null,
    difficultyIndex: null,
    difficulty: "INSUFFICIENT_DATA",
    updatedAt: null,
  },
  createdAt: "2026-09-26T07:00:00Z",
  updatedAt: "2026-09-26T07:00:00Z",
};

afterEach(() => vi.unstubAllGlobals());

it("uses the four concept review endpoints with scoped headers and matching payloads", async () => {
  const response = { modelVersion: "lexical-concept-v1", highConfidenceThreshold: 0.9, items: [] };
  const fetchMock = successfulFetch(response);
  const base = "http://localhost:8080";
  const scope = [base, session, "workspace-1", "import-1"] as const;
  const importPath = `${base}/api/v1/question-imports/import-1`;
  const generate = { subjectId: "subject-1", source: "PLATFORM" } as const;
  const review = { conceptIds: ["concept-1"], primaryConceptId: "concept-1" };
  await getImportConceptSuggestions(...scope);
  await generateImportConceptSuggestions(...scope, generate);
  await confirmImportConceptSuggestions(...scope, ["suggestion-1"]);
  await reviewImportCandidateConcepts(...scope, 2, review);
  const headers = { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" };
  const json = { ...headers, "Content-Type": "application/json" };
  expect(fetchMock.mock.calls).toEqual([
    [`${importPath}/concept-suggestions`, { headers }],
    [
      `${importPath}/concept-suggestions/generate`,
      { method: "POST", headers: json, body: JSON.stringify(generate) },
    ],
    [
      `${importPath}/concept-suggestions/confirmations`,
      { method: "POST", headers: json, body: JSON.stringify({ suggestionIds: ["suggestion-1"] }) },
    ],
    [
      `${importPath}/candidates/2/concept-mapping`,
      { method: "PUT", headers: json, body: JSON.stringify(review) },
    ],
  ]);
});

describe("question metadata API", () => {
  it.each([undefined, [], ["concept-1"]])(
    "sends mappings only when supplied: %j",
    async (conceptIds) => {
      const fetchMock = successfulFetch(question);
      const primaryConceptId = conceptIds?.[0] ?? null;
      const mapped = { ...input, conceptIds, primaryConceptId };
      await createQuestion("http://localhost:8080", session, "workspace-1", mapped);
      await updateQuestion("http://localhost:8080", session, "workspace-1", "question-1", mapped);
      const body = JSON.stringify(
        conceptIds === undefined
          ? input
          : {
              ...input,
              conceptIds,
              primaryConceptId,
              concepts: [],
            },
      );
      for (const call of [1, 2]) {
        expect(fetchMock).toHaveBeenNthCalledWith(
          call,
          expect.any(String),
          expect.objectContaining({ body }),
        );
      }
      expect(mapped.concepts).toEqual(input.concepts);
    },
  );

  it("transitions separately with expected version and an idempotency key", async () => {
    const fetchMock = successfulFetch(question);
    const input = { targetLifecycle: "READY" as const, expectedVersion: 1 };
    await transitionQuestionLifecycle(
      "http://localhost:8080",
      session,
      "workspace-1",
      "question-1",
      input,
    );
    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/questions/question-1/lifecycle-transitions",
      {
        method: "POST",
        headers: {
          Authorization: "Bearer test-access-token",
          "X-Tenant-Id": "workspace-1",
          "Content-Type": "application/json",
          "Idempotency-Key": expect.any(String),
        },
        body: JSON.stringify(input),
      },
    );
  });
  it("loads audit history with the current tenant and bearer token", async () => {
    const entries = [{ version: 1, visibility: "PRIVATE", sourceDocument: "Document" }];
    const fetchMock = successfulFetch(entries);
    await expect(
      getQuestionAudit("http://localhost:8080", session, "workspace-1", "question-1"),
    ).resolves.toEqual(entries);
    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/questions/question-1/audit",
      { headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" } },
    );
  });
  it("reloads the authoritative question with authentication and tenant context", async () => {
    const fetchMock = successfulFetch(question);
    await expect(
      getQuestion("http://localhost:8080", session, "workspace-1", question.id),
    ).resolves.toEqual(question);
    expect(fetchMock).toHaveBeenCalledWith("http://localhost:8080/api/v1/questions/question-1", {
      headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" },
    });
  });
  it("searches with metadata filters in the active tenant", async () => {
    const page = {
      items: [question],
      page: 0,
      size: 20,
      totalItems: 1,
      totalPages: 1,
      hasNext: false,
    };
    const fetchMock = successfulFetch(page);

    await expect(
      searchQuestions("http://localhost:8080", session, "workspace-1", {
        query: "đạo hàm",
        subject: "Toán",
        conceptId: "11111111-1111-4111-8111-111111111111",
        difficulty: "INSUFFICIENT_DATA",
        cognitiveLevel: "VAN_DUNG",
        lifecycle: "READY",
        quality: "INSUFFICIENT_DATA",
        exposure: "UNUSED",
        visibility: "PRIVATE",
      }),
    ).resolves.toEqual(page);
    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/questions?q=%C4%91%E1%BA%A1o+h%C3%A0m&subject=To%C3%A1n&conceptId=11111111-1111-4111-8111-111111111111&difficulty=INSUFFICIENT_DATA&cognitiveLevel=VAN_DUNG&lifecycle=READY&quality=INSUFFICIENT_DATA&exposure=UNUSED&visibility=PRIVATE&page=0&size=20",
      {
        headers: {
          Authorization: "Bearer test-access-token",
          "X-Tenant-Id": "workspace-1",
        },
      },
    );
  });

  it.each([
    [
      "create",
      () => createQuestion("http://localhost:8080", session, "workspace-1", input),
      "/api/v1/questions",
      "POST",
    ],
    [
      "update",
      () => updateQuestion("http://localhost:8080", session, "workspace-1", "question-1", input),
      "/api/v1/questions/question-1",
      "PATCH",
    ],
  ])("sends a tenant-scoped %s request", async (_name, invoke, path, method) => {
    const fetchMock = successfulFetch(question);
    vi.stubGlobal("crypto", { randomUUID: () => "question-request-key" });

    await expect(invoke()).resolves.toEqual(question);
    const expectedHeaders: Record<string, string> = {
      Authorization: "Bearer test-access-token",
      "Content-Type": "application/json",
      "X-Tenant-Id": "workspace-1",
    };
    if (method === "POST") expectedHeaders["Idempotency-Key"] = "question-request-key";
    expect(fetchMock).toHaveBeenCalledWith(`http://localhost:8080${path}`, {
      method,
      headers: expectedHeaders,
      body: JSON.stringify(input),
    });
  });

  it("saves metadata without lifecycle so status changes use the transition endpoint", async () => {
    const fetchMock = successfulFetch(question);
    await updateQuestion("http://localhost:8080", session, "workspace-1", "question-1", {
      ...input,
      expectedVersion: 2,
    });

    const options = fetchMock.mock.calls[0]?.[1] as RequestInit;
    expect(options.method).toBe("PATCH");
    const body = JSON.parse(options.body as string);
    expect(body).not.toHaveProperty("lifecycle");
    expect(body.expectedVersion).toBe(2);
  });

  it("uploads question images with author and tenant context", async () => {
    const image = {
      id: "image-1",
      purpose: "QUESTION_CONTENT" as const,
      url: "/api/v1/media/question-images/image-1/content",
    };
    const fetchMock = successfulFetch(image);
    vi.stubGlobal("crypto", { randomUUID: () => "question-image-key" });
    const file = new File([new Uint8Array([137, 80, 78, 71])], "graph.png", {
      type: "image/png",
    });

    await expect(
      uploadQuestionImage("http://localhost:8080", session, "workspace-1", file),
    ).resolves.toEqual(image);
    const options = fetchMock.mock.calls[0]?.[1] as RequestInit;
    expect(fetchMock.mock.calls[0]?.[0]).toBe("http://localhost:8080/api/v1/media/question-images");
    expect(options.method).toBe("POST");
    expect(options.headers).toEqual({
      Authorization: "Bearer test-access-token",
      "Idempotency-Key": "question-image-key",
      "X-Tenant-Id": "workspace-1",
    });
    expect(options.body).toBeInstanceOf(FormData);
    expect((options.body as FormData).get("file")).toBe(file);
  });

  it("loads protected question images with tenant context", async () => {
    const blob = new Blob(["image"], { type: "image/png" });
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, blob: () => Promise.resolve(blob) });
    vi.stubGlobal("fetch", fetchMock);

    await expect(
      loadQuestionImage(
        "http://localhost:8080",
        session,
        "workspace-1",
        "/api/v1/media/question-images/image-1/content",
      ),
    ).resolves.toBe(blob);
    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/media/question-images/image-1/content",
      {
        headers: {
          Authorization: "Bearer test-access-token",
          "X-Tenant-Id": "workspace-1",
        },
      },
    );
  });
});

function successfulFetch(data: unknown) {
  const fetchMock = vi.fn().mockResolvedValue({
    ok: true,
    status: 200,
    headers: new Headers({ "content-type": "application/json" }),
    json: () =>
      Promise.resolve({
        success: true,
        code: "REQUEST_SUCCEEDED",
        message: "Thành công.",
        data,
        meta: { timestamp: "2026-09-26T07:00:00Z", correlationId: "request-1" },
      }),
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

it("loads an immutable revision with authenticated tenant context", async () => {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(
      JSON.stringify({
        success: true,
        data: { id: "question-1", version: 1, content: "Nội dung cũ" },
      }),
      { status: 200, headers: { "Content-Type": "application/json" } },
    ),
  );
  vi.stubGlobal("fetch", fetchMock);
  const revision = await getQuestionRevision(
    "http://localhost:8080",
    session,
    "workspace-1",
    "question-1",
    1,
  );
  expect(revision.version).toBe(1);
  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/questions/question-1/versions/1",
    expect.objectContaining({
      headers: expect.objectContaining({
        Authorization: "Bearer test-access-token",
        "X-Tenant-Id": "workspace-1",
      }),
    }),
  );
});

it("deletes with expected version and current tenant authorization", async () => {
  const fetchMock = vi.fn().mockResolvedValue(new Response(null, { status: 204 }));
  vi.stubGlobal("fetch", fetchMock);
  await expect(
    deleteQuestion("http://localhost:8080", session, "workspace-1", "question-1", 3),
  ).resolves.toBeUndefined();
  expect(fetchMock).toHaveBeenCalledWith(
    "http://localhost:8080/api/v1/questions/question-1?expectedVersion=3",
    {
      method: "DELETE",
      headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" },
    },
  );
});
it("preserves published-question conflict details for the archive guidance", async () => {
  vi.stubGlobal(
    "fetch",
    vi.fn().mockResolvedValue(
      new Response(
        JSON.stringify({
          code: "QUESTION_ALREADY_PUBLISHED",
          detail: "Vui lòng chuyển sang Lưu trữ.",
        }),
        { status: 409, headers: { "Content-Type": "application/problem+json" } },
      ),
    ),
  );
  await expect(
    deleteQuestion("http://localhost:8080", session, "workspace-1", "question-1", 3),
  ).rejects.toMatchObject({
    code: "QUESTION_ALREADY_PUBLISHED",
    status: 409,
    message: "Vui lòng chuyển sang Lưu trữ.",
  });
});

describe("question import review API", () => {
  it("uploads a binary document with current tenant and authorization, without auto-saving questions", async () => {
    const result = { id: "import-1", candidates: [{ unresolved: ["answer"] }] };
    const fetchMock = successfulFetch(result);
    const file = new File(["document"], "questions.docx", {
      type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    });
    await expect(
      extractQuestions("http://localhost:8080", session, "workspace-1", file),
    ).resolves.toEqual(result);
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const [url, options] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe("http://localhost:8080/api/v1/question-imports");
    expect(options.headers).toMatchObject({
      Authorization: "Bearer test-access-token",
      "X-Tenant-Id": "workspace-1",
      "Idempotency-Key": expect.any(String),
    });
    expect(options.headers).not.toHaveProperty("Content-Type");
    expect((options.body as FormData).get("file")).toBe(file);
  });
  it("resumes review with tenant authorization", async () => {
    const fetchMock = successfulFetch({ id: "import-1" });
    await getQuestionImport("http://localhost:8080", session, "workspace-1", "import-1");
    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/question-imports/import-1",
      { headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" } },
    );
  });
  it("sends corrected fields and explicit teacher and duplicate acknowledgements", async () => {
    const fetchMock = successfulFetch(question);
    await verifyImportedQuestion(
      "http://localhost:8080",
      session,
      "workspace-1",
      "import-1",
      2,
      input,
      [...importFields],
      true,
    );
    const [url, options] = fetchMock.mock.calls[0] as [string, RequestInit];
    expect(url).toBe(
      "http://localhost:8080/api/v1/question-imports/import-1/candidates/2/verification",
    );
    expect(JSON.parse(String(options.body))).toEqual({
      question: input,
      verifiedFields: importFields,
      allowDuplicate: true,
    });
    expect(options.headers).toMatchObject({
      Authorization: "Bearer test-access-token",
      "X-Tenant-Id": "workspace-1",
    });
  });
  it("surfaces server rejection when an answer is unresolved", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn().mockResolvedValue({
        ok: false,
        status: 422,
        headers: new Headers({ "content-type": "application/problem+json" }),
        json: async () => ({
          code: "INVALID_QUESTION_ANSWER",
          detail: "Câu trắc nghiệm phải có đúng một đáp án đúng.",
        }),
      }),
    );
    await expect(
      verifyImportedQuestion(
        "http://localhost:8080",
        session,
        "workspace-1",
        "import-1",
        0,
        input,
        [...importFields],
        false,
      ),
    ).rejects.toThrow("Câu trắc nghiệm phải có đúng một đáp án đúng.");
  });
  it("downloads source with authorization and denies failed downloads", async () => {
    const blob = new Blob(["DOCX"], {
      type: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    });
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, blob: async () => blob });
    vi.stubGlobal("fetch", fetchMock);
    await expect(
      downloadImportSource("http://localhost:8080", session, "workspace-1", "import-1"),
    ).resolves.toBe(blob);
    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/question-imports/import-1/source",
      { headers: { Authorization: "Bearer test-access-token", "X-Tenant-Id": "workspace-1" } },
    );
    fetchMock.mockResolvedValueOnce({ ok: false });
    await expect(
      downloadImportSource("http://localhost:8080", session, "workspace-1", "import-1"),
    ).rejects.toThrow("Không thể tải tài liệu gốc");
  });
});

describe("DOCX job and bulk review API", () => {
  it("lists owner imports with status and page", async () => {
    const { listQuestionImports } = await import("./api");
    const fetchMock = successfulFetch([]);
    await listQuestionImports("http://localhost:8080", session, "workspace-1", "FAILED", 2);
    expect(fetchMock).toHaveBeenCalledWith(
      "http://localhost:8080/api/v1/question-imports?page=2&status=FAILED",
      expect.objectContaining({
        headers: expect.objectContaining({
          Authorization: "Bearer test-access-token",
          "X-Tenant-Id": "workspace-1",
        }),
      }),
    );
  });
  it("sends state-based import actions without unused idempotency keys", async () => {
    const api = await import("./api");
    const fetchMock = successfulFetch({});
    await api.retryQuestionImport("http://localhost:8080", session, "workspace-1", "import-1");
    await api.discardImportedQuestion(
      "http://localhost:8080",
      session,
      "workspace-1",
      "import-1",
      2,
    );
    const taxonomy = {
      candidateIndexes: [0, 2],
      subject: "toan-12",
      cognitiveLevel: "NHAN_BIET" as const,
      concepts: ["Số học"],
    };
    await api.assignImportTaxonomy(
      "http://localhost:8080",
      session,
      "workspace-1",
      "import-1",
      taxonomy,
    );
    await api.verifyImportedQuestions(
      "http://localhost:8080",
      session,
      "workspace-1",
      "import-1",
      [0, 2],
    );
    expect(fetchMock.mock.calls.map((call) => call[0])).toEqual(
      ["retry", "candidates/2/discard", "taxonomy", "verifications"].map(
        (path) => `http://localhost:8080/api/v1/question-imports/import-1/${path}`,
      ),
    );
    for (const call of fetchMock.mock.calls) {
      expect(call[1]).toMatchObject({
        method: "POST",
        headers: { "X-Tenant-Id": "workspace-1" },
      });
      expect((call[1] as RequestInit).headers).not.toHaveProperty("Idempotency-Key");
    }
    expect(JSON.parse((fetchMock.mock.calls[2][1] as RequestInit).body as string)).toEqual(
      taxonomy,
    );
    expect(JSON.parse((fetchMock.mock.calls[3][1] as RequestInit).body as string)).toEqual({
      candidateIndexes: [0, 2],
    });
  });
  it("loads temporary import media with tenant and authorization headers", async () => {
    const { loadQuestionImage } = await import("./api");
    const fetchMock = vi
      .fn()
      .mockResolvedValue({ ok: true, blob: () => Promise.resolve(new Blob(["image"])) });
    vi.stubGlobal("fetch", fetchMock);
    const path = `/api/v1/question-imports/import-1/media/${"a".repeat(64)}`;
    await loadQuestionImage("http://localhost:8080", session, "workspace-1", path);
    expect(fetchMock).toHaveBeenCalledWith(
      `http://localhost:8080${path}`,
      expect.objectContaining({
        headers: expect.objectContaining({ "X-Tenant-Id": "workspace-1" }),
      }),
    );
  });
});
