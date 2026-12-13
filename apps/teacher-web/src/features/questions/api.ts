import type { LoginSession } from "@teachmate/auth";
import { requestApi } from "@teachmate/api-client";

export type CognitiveLevel = "NHAN_BIET" | "THONG_HIEU" | "VAN_DUNG" | "VAN_DUNG_CAO";
export type EmpiricalDifficulty = "INSUFFICIENT_DATA" | "HARD" | "MEDIUM" | "EASY";
export type QuestionType = "MULTIPLE_CHOICE" | "TRUE_FALSE" | "SHORT_ANSWER" | "ESSAY";
export type QuestionLifecycle =
  | "DRAFT"
  | "READY"
  | "REVIEW"
  | "APPROVED"
  | "ARCHIVED"
  | "PILOT"
  | "CALIBRATED"
  | "PRODUCTION"
  | "RETIRED";
export type QuestionQuality = "INSUFFICIENT_DATA" | "SUFFICIENT_SAMPLE";
export type QuestionExposure = "UNUSED" | "USED";
export type QuestionVisibility = "PRIVATE" | "ORGANIZATION" | "PLATFORM" | "LICENSED";
export type AnswerItem = { itemKey: "A" | "B" | "C" | "D"; content: string; correct: boolean };

export type QuestionStatistics = {
  sampleSize: number;
  correctCount: number;
  correctRate: number | null;
  difficultyIndex: number | null;
  difficulty: EmpiricalDifficulty;
  updatedAt: string | null;
};

export type QuestionConceptMapping = {
  conceptId: string;
  primary: boolean;
  name: string | null;
  subjectName: string | null;
  chapterName: string | null;
  lessonName: string | null;
  source: "WORKSPACE" | "PLATFORM" | null;
  selectable: boolean;
};

export type Question = {
  id: string;
  workspaceId: string;
  authorId: string;
  authorEmail: string;
  handoverEligible?: boolean;
  content: string;
  type: QuestionType;
  answerItems: AnswerItem[];
  shortAnswer: string | null;
  shortAnswerMaxLength: number | null;
  gradingGuide: string | null;
  subject: string;
  expectedTimeSeconds: number;
  cognitiveLevel: CognitiveLevel;
  lifecycle: QuestionLifecycle;
  quality: QuestionQuality;
  exposure: QuestionExposure;
  visibility: QuestionVisibility;
  source: string | null;
  sourceDocument: string | null;
  sourceVersion: string | null;
  sourceExam: string | null;
  importBatch: string | null;
  sourcePage: number | null;
  version: number;
  concepts: string[];
  conceptMappings?: QuestionConceptMapping[];
  statistics: QuestionStatistics;
  createdAt: string;
  updatedAt: string;
};

export type SaveQuestionInput = Pick<
  Question,
  | "content"
  | "type"
  | "answerItems"
  | "shortAnswer"
  | "shortAnswerMaxLength"
  | "gradingGuide"
  | "subject"
  | "expectedTimeSeconds"
  | "cognitiveLevel"
  | "visibility"
  | "concepts"
> & {
  conceptIds?: string[];
  primaryConceptId?: string | null;
  source?: string;
  sourceDocument?: string;
  sourceVersion?: string;
  sourceExam?: string;
  importBatch?: string;
  sourcePage?: number | null;
  expectedVersion?: number;
};

export type QuestionFilters = {
  query?: string;
  subject?: string;
  conceptId?: string;
  difficulty?: EmpiricalDifficulty;
  cognitiveLevel?: CognitiveLevel;
  lifecycle?: QuestionLifecycle;
  quality?: QuestionQuality;
  exposure?: QuestionExposure;
  visibility?: QuestionVisibility;
  handoverOnly?: boolean;
  page?: number;
  size?: number;
};

export type QuestionPage = {
  items: Question[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  hasNext: boolean;
};

export type QuestionImage = {
  id: string;
  purpose: "QUESTION_CONTENT";
  url: string;
};

export type QuestionAuditEntry = {
  actorId: string;
  action: "CREATED" | "UPDATED" | "TRANSITIONED" | "OWNERSHIP_TRANSFERRED";
  previousAuthorId?: string | null;
  newAuthorId?: string | null;
  reason?: string | null;
  authorMembershipState?: "NO_ACTIVE_MEMBERSHIP" | null;
  lifecycle?: QuestionLifecycle | null;
  fromLifecycle?: QuestionLifecycle | null;
  toLifecycle?: QuestionLifecycle | null;
  version: number;
  visibility: QuestionVisibility;
  source: string | null;
  sourceDocument: string | null;
  sourceVersion: string | null;
  sourceExam: string | null;
  importBatch: string | null;
  sourcePage: number | null;
  occurredAt: string;
};

export function getQuestionAudit(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
): Promise<QuestionAuditEntry[]> {
  return requestApi<QuestionAuditEntry[]>(baseUrl, `/api/v1/questions/${questionId}/audit`, {
    headers: headers(session, workspaceId),
  });
}

export async function searchQuestions(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  filters: QuestionFilters = {},
): Promise<QuestionPage> {
  const query = new URLSearchParams();
  if (filters.handoverOnly) query.set("handoverOnly", "true");
  if (filters.query) query.set("q", filters.query);
  if (filters.subject) query.set("subject", filters.subject);
  if (filters.conceptId) query.set("conceptId", filters.conceptId);
  if (filters.difficulty) query.set("difficulty", filters.difficulty);
  if (filters.cognitiveLevel) query.set("cognitiveLevel", filters.cognitiveLevel);
  if (filters.lifecycle) query.set("lifecycle", filters.lifecycle);
  if (filters.quality) query.set("quality", filters.quality);
  if (filters.exposure) query.set("exposure", filters.exposure);
  if (filters.visibility) query.set("visibility", filters.visibility);
  query.set("page", String(filters.page ?? 0));
  query.set("size", String(filters.size ?? 20));
  const suffix = query.size ? `?${query.toString()}` : "";
  return requestApi<QuestionPage>(baseUrl, `/api/v1/questions${suffix}`, {
    headers: headers(session, workspaceId),
  });
}

export function createQuestion(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  input: SaveQuestionInput,
): Promise<Question> {
  return requestApi<Question>(baseUrl, "/api/v1/questions", {
    method: "POST",
    headers: {
      ...headers(session, workspaceId),
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
    },
    body: saveQuestionBody(input),
  });
}

export function updateQuestion(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
  input: SaveQuestionInput,
): Promise<Question> {
  return requestApi<Question>(baseUrl, `/api/v1/questions/${questionId}`, {
    method: "PATCH",
    headers: { ...headers(session, workspaceId), "Content-Type": "application/json" },
    body: saveQuestionBody(input),
  });
}

function saveQuestionBody(input: SaveQuestionInput): string {
  const { conceptIds, primaryConceptId, ...fields } = input;
  return JSON.stringify(
    conceptIds === undefined
      ? fields
      : { ...fields, conceptIds, primaryConceptId: primaryConceptId ?? null, concepts: [] },
  );
}

export function uploadQuestionImage(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  file: File,
): Promise<QuestionImage> {
  const body = new FormData();
  body.set("file", file);
  return requestApi<QuestionImage>(baseUrl, "/api/v1/media/question-images", {
    method: "POST",
    headers: {
      ...headers(session, workspaceId),
      "Idempotency-Key": crypto.randomUUID(),
    },
    body,
  });
}

export async function loadQuestionImage(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  path: string,
): Promise<Blob> {
  const response = await fetch(`${baseUrl}${path}`, {
    headers: headers(session, workspaceId),
  });
  if (!response.ok) throw new Error("Không thể tải hình minh họa câu hỏi.");
  return response.blob();
}

function headers(session: LoginSession, workspaceId: string) {
  return {
    Authorization: `Bearer ${session.accessToken}`,
    "X-Tenant-Id": workspaceId,
  };
}

export type QuestionRevision = Pick<
  Question,
  | "id"
  | "version"
  | "content"
  | "type"
  | "answerItems"
  | "shortAnswer"
  | "shortAnswerMaxLength"
  | "gradingGuide"
  | "lifecycle"
  | "updatedAt"
>;
export function getQuestionRevision(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
  version: number,
  signal?: AbortSignal,
): Promise<QuestionRevision> {
  return requestApi<QuestionRevision>(
    baseUrl,
    `/api/v1/questions/${questionId}/versions/${version}`,
    { headers: headers(session, workspaceId), signal },
  );
}

export type QuestionUsageStatistics = {
  usageCount: number;
  exposureCount: number;
  answeredCount: number;
};

export function getQuestionUsageStatistics(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
  version: number,
  signal: AbortSignal,
): Promise<QuestionUsageStatistics> {
  return requestApi<QuestionUsageStatistics>(
    baseUrl,
    `/api/v1/questions/${encodeURIComponent(questionId)}/versions/${version}/usage-statistics`,
    { headers: headers(session, workspaceId), signal, cache: "no-store" },
  );
}

export function deleteQuestion(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
  expectedVersion: number,
): Promise<void> {
  return requestApi<void>(
    baseUrl,
    `/api/v1/questions/${questionId}?expectedVersion=${expectedVersion}`,
    { method: "DELETE", headers: headers(session, workspaceId) },
  );
}

export function getQuestion(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
): Promise<Question> {
  return requestApi<Question>(baseUrl, `/api/v1/questions/${questionId}`, {
    headers: headers(session, workspaceId),
  });
}

export function transitionQuestionLifecycle(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
  input: { targetLifecycle: QuestionLifecycle; expectedVersion: number },
): Promise<Question> {
  return requestApi<Question>(baseUrl, `/api/v1/questions/${questionId}/lifecycle-transitions`, {
    method: "POST",
    headers: {
      ...headers(session, workspaceId),
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
    },
    body: JSON.stringify(input),
  });
}

export type QuestionHandoverTarget = {
  accountId: string;
  displayName?: string | null;
  email: string;
};

export function listQuestionHandoverTargets(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
): Promise<QuestionHandoverTarget[]> {
  return requestApi(baseUrl, `/api/v1/questions/${questionId}/handover-targets`, {
    headers: headers(session, workspaceId),
  });
}

export function saveQuestionHandover(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  questionId: string,
  input:
    | { action: "transfer"; newAuthorAccountId: string; expectedVersion: number; reason: string }
    | { action: "archive"; expectedVersion: number; reason: string },
): Promise<Question> {
  const { action, ...body } = input;
  const path = action === "transfer" ? "ownership-transfers" : "handover-archives";
  return requestApi(baseUrl, `/api/v1/questions/${questionId}/${path}`, {
    method: "POST",
    headers: { ...headers(session, workspaceId), "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
}

export const importFields = [
  "content",
  "type",
  "options",
  "mediaFormula",
  "answer",
  "taxonomy",
] as const;
export type ImportField = (typeof importFields)[number];
export type ExtractedQuestion = {
  content: string;
  type: QuestionType | null;
  answerItems: AnswerItem[];
  shortAnswer: string | null;
  shortAnswerMaxLength: number | null;
  gradingGuide: string | null;
  subject: string | null;
  expectedTimeSeconds: number | null;
  cognitiveLevel: CognitiveLevel | null;
  concepts: string[];
  conceptIds?: string[];
  primaryConceptId?: string | null;
  confidence: Record<ImportField, number> & { subject?: number };
  unresolved: ImportField[];
  duplicateOf: string | null;
  savedQuestionId: string | null;
  sourceRef: string;
  section: "I" | "II" | "III" | null;
  pageStart: number | null;
  pageEnd: number | null;
  pageEstimated: boolean;
  status: "PENDING" | "VERIFIED" | "DISCARDED";
};
export type ImportStatus =
  "QUEUED" | "PROCESSING" | "REVIEW_REQUIRED" | "COMPLETED" | "FAILED" | "EXPIRED";
export type BulkImportResult = {
  index: number;
  result:
    | "VERIFIED"
    | "SKIPPED_UNRESOLVED"
    | "SKIPPED_DUPLICATE"
    | "ALREADY_VERIFIED"
    | "SKIPPED_DISCARDED"
    | "FAILED";
  questionId: string | null;
};
export type QuestionImport = {
  id: string;
  fileName: string;
  sourcePurgedAt?: string | null;
  extractorVersion: string;
  status: ImportStatus;
  errorCode: string | null;
  attempts: number;
  manualRetries: number;
  pageCount: number | null;
  pageEstimated: boolean;
  subject: string | null;
  updatedAt: string;
  checkpoint: string;
  candidates: ExtractedQuestion[];
  createdAt: string;
};

export type ConceptSuggestion = {
  suggestionId: string;
  conceptId: string;
  label: {
    name: string;
    subjectName: string;
    chapterName: string;
    lessonName: string;
    platform: boolean;
    selectable: boolean;
  } | null;
  confidence: number | null;
  highConfidence: boolean;
  origin: "AI" | "TEACHER";
  modelVersion: string | null;
  status: "SUGGESTED" | "CONFIRMED";
  primary: boolean;
  reviewedBy: string | null;
  reviewedAt: string | null;
  reviewMode: "BULK" | "SINGLE" | null;
};

export type CandidateConceptQueueItem = {
  candidateIndex: number;
  candidateStatus: ExtractedQuestion["status"];
  locked: boolean;
  confirmed: ConceptSuggestion[];
  open: ConceptSuggestion[];
};

export type ConceptSuggestionQueue = {
  modelVersion: string;
  highConfidenceThreshold: number;
  items: CandidateConceptQueueItem[];
};

export type ConceptSuggestionConfirmation = {
  suggestionId: string;
  candidateIndex: number | null;
  result:
    | "CONFIRMED"
    | "SKIPPED_LOW_CONFIDENCE"
    | "SKIPPED_LOCKED"
    | "SKIPPED_NOT_PENDING"
    | "SKIPPED_UNAVAILABLE"
    | "NOT_FOUND";
};

export type ConfirmConceptSuggestionsResult = {
  results: ConceptSuggestionConfirmation[];
  queue: ConceptSuggestionQueue;
};
export function extractQuestions(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  file: File,
): Promise<QuestionImport> {
  const body = new FormData();
  body.set("file", file);
  return requestApi(baseUrl, "/api/v1/question-imports", {
    method: "POST",
    headers: { ...headers(session, workspaceId), "Idempotency-Key": crypto.randomUUID() },
    body,
  });
}
export function getQuestionImport(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  id: string,
): Promise<QuestionImport> {
  return requestApi(baseUrl, `/api/v1/question-imports/${id}`, {
    headers: headers(session, workspaceId),
  });
}
export function verifyImportedQuestion(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  id: string,
  index: number,
  question: SaveQuestionInput,
  verifiedFields: ImportField[],
  allowDuplicate: boolean,
): Promise<Question> {
  return requestApi(baseUrl, `/api/v1/question-imports/${id}/candidates/${index}/verification`, {
    method: "POST",
    headers: {
      ...headers(session, workspaceId),
      "Content-Type": "application/json",
      "Idempotency-Key": crypto.randomUUID(),
    },
    body: JSON.stringify({ question, verifiedFields, allowDuplicate }),
  });
}
export async function downloadImportSource(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  id: string,
): Promise<Blob> {
  const response = await fetch(`${baseUrl}/api/v1/question-imports/${id}/source`, {
    headers: headers(session, workspaceId),
  });
  if (!response.ok)
    throw new Error("Không thể tải tài liệu gốc. Vui lòng kiểm tra quyền truy cập.");
  return response.blob();
}

export function listQuestionImports(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  status?: ImportStatus,
  page = 0,
): Promise<QuestionImport[]> {
  return requestApi(
    baseUrl,
    `/api/v1/question-imports?page=${page}${status ? `&status=${status}` : ""}`,
    { headers: headers(session, workspaceId) },
  );
}
function importAction<T>(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  id: string,
  action: string,
  body?: unknown,
): Promise<T> {
  return requestApi(baseUrl, `/api/v1/question-imports/${id}/${action}`, {
    method: "POST",
    headers: {
      ...headers(session, workspaceId),
      "Content-Type": "application/json",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
}
export function getImportConceptSuggestions(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  importId: string,
): Promise<ConceptSuggestionQueue> {
  return requestApi(baseUrl, `/api/v1/question-imports/${importId}/concept-suggestions`, {
    headers: headers(session, workspaceId),
  });
}

export function generateImportConceptSuggestions(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  importId: string,
  input: { subjectId: string; source: "WORKSPACE" | "PLATFORM" },
): Promise<ConceptSuggestionQueue> {
  return importAction(
    baseUrl,
    session,
    workspaceId,
    importId,
    "concept-suggestions/generate",
    input,
  );
}

export function confirmImportConceptSuggestions(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  importId: string,
  suggestionIds: string[],
): Promise<ConfirmConceptSuggestionsResult> {
  return importAction(
    baseUrl,
    session,
    workspaceId,
    importId,
    "concept-suggestions/confirmations",
    {
      suggestionIds,
    },
  );
}

export function reviewImportCandidateConcepts(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  importId: string,
  candidateIndex: number,
  input: { conceptIds: string[]; primaryConceptId?: string | null },
): Promise<ConceptSuggestionQueue> {
  return requestApi(
    baseUrl,
    `/api/v1/question-imports/${importId}/candidates/${candidateIndex}/concept-mapping`,
    {
      method: "PUT",
      headers: { ...headers(session, workspaceId), "Content-Type": "application/json" },
      body: JSON.stringify(input),
    },
  );
}

export function retryQuestionImport(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  id: string,
): Promise<QuestionImport> {
  return importAction(baseUrl, session, workspaceId, id, "retry");
}
export function discardImportedQuestion(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  id: string,
  index: number,
): Promise<QuestionImport> {
  return importAction(baseUrl, session, workspaceId, id, `candidates/${index}/discard`);
}
export function assignImportTaxonomy(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  id: string,
  input: {
    candidateIndexes: number[];
    subject: string;
    cognitiveLevel: CognitiveLevel;
    concepts: string[];
  },
): Promise<QuestionImport> {
  return importAction(baseUrl, session, workspaceId, id, "taxonomy", input);
}
export function verifyImportedQuestions(
  baseUrl: string,
  session: LoginSession,
  workspaceId: string,
  id: string,
  candidateIndexes: number[],
): Promise<BulkImportResult[]> {
  return importAction(baseUrl, session, workspaceId, id, "verifications", { candidateIndexes });
}
