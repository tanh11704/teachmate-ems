import type { CognitiveLevel, QuestionType } from "../questions/api";
import { requestApi } from "@teachmate/api-client";
import type { LoginSession } from "@teachmate/auth";

export type AssessmentType = "QUIZ" | "HOMEWORK" | "DIAGNOSTIC" | "MOCK" | "DRILL";
export type AssessmentStatus = "DRAFT" | "PUBLISHED";

export type RepetitionMode = "UNSEEN_ONLY" | "PREVIOUSLY_INCORRECT" | "ALLOW_REPEAT" | "MIXED";
export type RepetitionPolicy = {
  mode: RepetitionMode;
  unseenPercent: number | null;
  minReuseIntervalDays: number | null;
  maxExposuresPerStudent: number | null;
};
export type AssessmentPolicy = {
  repetition?: RepetitionPolicy;
  durationSeconds: number;
  maxAttempts: number;
  feedbackReleaseMode: "AFTER_WINDOW_CLOSE" | "AFTER_FINAL_SUBMISSION" | "MANUAL_RELEASE";
  feedbackDetailLevel: "SCORE_ONLY" | "SCORE_AND_CORRECTNESS" | "FULL_EXPLANATION";
  shuffleQuestions: boolean;
  shuffleAnswers: boolean;
  opensAt: string;
  closesAt: string;
  reconnectGraceSeconds: number;
};
export type Assessment = {
  id: string;
  workspaceId: string;
  title: string;
  type: AssessmentType;
  status: AssessmentStatus;
  ownerId: string;
  policySnapshot: {
    assessmentId: string;
    workspaceId: string;
    version: number;
    policy: AssessmentPolicy;
    createdBy: string;
    createdAt: string;
  };
};
export type PolicyWarning =
  | "WINDOW_ALREADY_CLOSED"
  | "DURATION_EXCEEDS_WINDOW"
  | "EARLY_FEEDBACK_WITH_RETAKES"
  | "UNSEEN_ONLY_MAY_REDUCE_COVERAGE"
  | "PREVIOUSLY_INCORRECT_NEEDS_HISTORY"
  | "MIXED_RATIO_MAY_REDUCE_COVERAGE";
export type AssessmentPage = { items: Assessment[]; nextCursor: string | null; hasMore: boolean };
export type ConfiguredAssessment = Assessment & { warnings: PolicyWarning[] };
export type PolicyPreview = {
  policy: AssessmentPolicy;
  serverTime: string;
  availabilityStatus: "NOT_OPEN_YET" | "OPEN" | "CLOSED";
  canStartNow: boolean;
  hypotheticalStartAt: string | null;
  hypotheticalDeadlineAt: string | null;
  latestFullDurationStartAt: string | null;
  warnings: PolicyWarning[];
};
export function assessmentApi(baseUrl: string, session: LoginSession, workspaceId: string) {
  const headers = {
    Authorization: `Bearer ${session.accessToken}`,
    "X-Tenant-Id": workspaceId,
    "Content-Type": "application/json",
  };
  return {
    blueprint: (id: string) =>
      requestApi<AssessmentBlueprint>(baseUrl, `/api/v1/assessments/${id}/blueprint`, { headers }),
    saveBlueprint: (
      id: string,
      expectedBlueprintVersion: number,
      pointsPerItem: number,
      cells: BlueprintCellInput[],
    ) =>
      requestApi<AssessmentBlueprint>(baseUrl, `/api/v1/assessments/${id}/blueprint`, {
        method: "PUT",
        headers,
        body: JSON.stringify({ expectedBlueprintVersion, pointsPerItem, cells }),
      }),
    generate: (id: string, generationId: string, body: GenerateAssessmentRequest) =>
      requestApi<BlueprintGeneration>(
        baseUrl,
        `/api/v1/assessments/${id}/blueprint-generations/${generationId}`,
        { method: "PUT", headers, body: JSON.stringify(body) },
      ),
    items: (id: string) =>
      requestApi<AssessmentItems>(baseUrl, `/api/v1/assessments/${id}/items`, { headers }),
    saveItems: (id: string, expectedItemsVersion: number, items: AssessmentItemInput[]) =>
      requestApi<AssessmentItems>(baseUrl, `/api/v1/assessments/${id}/items`, {
        method: "PUT",
        headers,
        body: JSON.stringify({ expectedItemsVersion, items }),
      }),
    list: (cursor?: string) =>
      requestApi<AssessmentPage>(
        baseUrl,
        `/api/v1/assessments${cursor ? `?cursor=${encodeURIComponent(cursor)}` : ""}`,
        { headers },
      ),
    configure: (
      id: string,
      title: string,
      type: AssessmentType,
      expectedVersion: number,
      policy: AssessmentPolicy,
    ) =>
      requestApi<ConfiguredAssessment>(baseUrl, `/api/v1/assessments/${id}`, {
        method: "PUT",
        headers,
        body: JSON.stringify({ title, type, expectedVersion, policy }),
      }),
    preview: (policy: AssessmentPolicy) =>
      requestApi<PolicyPreview>(baseUrl, "/api/v1/assessments/policy-previews", {
        method: "POST",
        headers: { ...headers, "Idempotency-Key": crypto.randomUUID() },
        body: JSON.stringify(policy),
      }),
  };
}

// Inputs and display use the system's agreed timezone, independently of browser timezone.
export function fromVietnamTime(value: string): string {
  return new Date(`${value}${value.length === 16 ? ":00" : ""}+07:00`).toISOString();
}
export function toVietnamTime(value: string): string {
  return new Date(new Date(value).getTime() + 7 * 60 * 60 * 1000).toISOString().slice(0, 19);
}

export type AssessmentItemEligibility =
  "ELIGIBLE" | "NOT_FOUND" | "NOT_READY" | "LICENSE_REQUIRED" | "VERSION_OUTDATED";
export type AssessmentItemQuestion = {
  content: string;
  type: QuestionType;
  options: { itemKey: "A" | "B" | "C" | "D"; content: string }[];
  shortAnswerMaxLength: number | null;
  subject: string;
  cognitiveLevel: CognitiveLevel;
  expectedTimeSeconds: number;
  concepts: string[];
};
export type AssessmentItemInput = { questionId: string; questionVersion: number; points: number };
export type AssessmentItem = AssessmentItemInput & {
  position: number;
  latestQuestionVersion: number;
  eligibility: AssessmentItemEligibility;
  question: AssessmentItemQuestion | null;
};
export type AssessmentItems = {
  assessmentId: string;
  itemsVersion: number;
  itemCount: number;
  totalPoints: number;
  totalExpectedTimeSeconds: number;
  items: AssessmentItem[];
};

export type BlueprintLevel = CognitiveLevel;
export type BlueprintConcept = {
  name: string;
  subjectName: string | null;
  chapterName: string | null;
  lessonName: string | null;
};
export type BlueprintCellInput = {
  conceptId: string;
  cognitiveLevel: BlueprintLevel;
  questionCount: number;
};
export type BlueprintCell = BlueprintCellInput & {
  position: number;
  concept: BlueprintConcept | null;
  availableCount: number | null;
};
export type BlueprintCoverageCell = {
  position: number;
  conceptId: string;
  concept: BlueprintConcept | null;
  cognitiveLevel: BlueprintLevel;
  requested: number;
  available: number;
  selected: number;
  shortfall: number;
};
export type BlueprintGeneration = {
  id: string;
  blueprintVersion: number;
  seed: number;
  seedSource: "CLIENT" | "SERVER";
  algorithm: "SEEDED_SHUFFLE_V1";
  status: "APPLIED" | "INCOMPLETE";
  requestedCount: number;
  selectedCount: number;
  shortfall: number;
  candidateFingerprint: string;
  baseItemsVersion: number;
  resultItemsVersion: number | null;
  generatedBy: string;
  generatedAt: string;
  cells: BlueprintCoverageCell[];
  items: { position: number; cellPosition: number; questionId: string; questionVersion: number }[];
};
export type AssessmentBlueprint = {
  assessmentId: string;
  blueprintVersion: number;
  itemsVersion: number;
  pointsPerItem: number;
  totalQuestionCount: number;
  cells: BlueprintCell[];
  latestGeneration: BlueprintGeneration | null;
};
export type GenerateAssessmentRequest = {
  blueprintVersion: number;
  expectedItemsVersion: number;
  seed: number | null;
};
