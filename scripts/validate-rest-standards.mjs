import fs from "node:fs";
import YAML from "yaml";

const file = process.argv[2] ?? "contracts/openapi/openapi-skeleton.yaml";
const api = YAML.parse(fs.readFileSync(file, "utf8"));
const failures = [];
const fail = (message) => failures.push(message);
const refName = (entry) => entry?.$ref?.split("/").at(-1);
const parameters = (pathItem, operation) =>
  [...(pathItem.parameters ?? []), ...(operation.parameters ?? [])].map(
    (entry) => api.components.parameters[refName(entry)] ?? entry,
  );
const hasParameter = (items, name, location) =>
  items.some((entry) => entry.name === name && entry.in === location);
const responseRef = (response) => refName(response);
const publicPaths = new Set([
  "POST /auth/login",
  "POST /auth/register",
  "POST /auth/email-verifications/confirm",
  "POST /auth/email-verifications/resend",
  "POST /auth/google",
  "POST /auth/token",
  "POST /auth/refresh",
  "POST /auth/logout",
  "GET /teacher-discovery/profiles",
  "GET /teacher-discovery/profiles/{profileId}",
  "GET /media/{mediaId}/content",
]);
const idempotencyExceptions = new Set([
  // Moderation deduplicates one report per active case and one appeal per decision.
  // Locked state transitions reject repeated decisions or resolutions with 409.
  "POST /abuse-reports",
  "POST /admin/moderation/cases/{caseId}/decisions",
  "POST /admin/moderation/appeals/{appealId}/resolution",
  "POST /moderation/me/decisions/{decisionId}/appeals",
  // Group names are unique per classroom; retries return 409 STUDENT_GROUP_NAME_TAKEN
  "POST /classrooms/{classroomId}/groups",
  // Adding members is state-idempotent under the class lock
  "POST /classrooms/{classroomId}/groups/{groupId}/members",
  // Retry resumes the student's live attempt under the assignment/student lock.
  "POST /attempts",
  // One immutable release per assignment returns the original receipt and records audit once.
  "POST /assessments/{assessmentId}/assignments/{assignmentId}/feedback-release",
  // TM-143 uses unique feedback and regrade business keys for replay.
  // Dismissal is a guarded status transition. Preview is read-only.
  "POST /attempts/{attemptId}/questions/{questionId}/feedback",
  "POST /assessments/{assessmentId}/assignments/{assignmentId}/question-feedback/{feedbackId}/dismissal",
  "POST /assessments/{assessmentId}/assignments/{assignmentId}/regrade-previews",
  "POST /assessments/{assessmentId}/assignments/{assignmentId}/regrades",
  // Platform locks use row locks and strict status transitions; replay returns 409 without another audit.
  "POST /admin/accounts/{accountId}/lock",
  "POST /admin/accounts/{accountId}/unlock",
  "POST /admin/tenants/{workspaceId}/lock",
  "POST /admin/tenants/{workspaceId}/unlock",
  // Import actions use locked candidate/job state, without header-keyed replay.
  "POST /question-imports/{importId}/retry",
  "POST /question-imports/{importId}/candidates/{candidateIndex}/discard",
  "POST /question-imports/{importId}/taxonomy",
  "POST /question-imports/{importId}/verifications",
  "POST /question-imports/{importId}/concept-suggestions/generate",
  "POST /question-imports/{importId}/concept-suggestions/confirmations",
  // TM-173 locks the question and rejects repeated expectedVersion values with 409.
  "POST /questions/{questionId}/ownership-transfers",
  "POST /questions/{questionId}/handover-archives",
  // Pack transitions replay by state or reject a stale state/version under a row lock.
  "POST /marketplace/question-packs/authoring/drafts/{packId}/review-submissions",
  "POST /marketplace/question-packs/reviews/{packId}/returns",
  "POST /marketplace/question-packs/listings/{packId}/price-versions",
  "POST /marketplace/question-packs/listings/{packId}/unlisting",
  // expectedVersion is compare-and-set; retries return STALE without another release.
  "POST /curriculum/platform/releases",
  // Plan codes are unique; retries return 409 PLAN_CODE_TAKEN.
  "POST /subscription/plans",
  // Flag keys are unique; retries return 409 FEATURE_FLAG_KEY_TAKEN.
  "POST /feature-flags",
  // expectedLatestVersion is compare-and-set; retries return 409 PLAN_VERSION_CONFLICT.
  "POST /subscription/plans/{planCode}/versions",
  // TM-108: the unique open subscription rejects repeated creation with 409.
  "POST /subscription/workspaces/{workspaceId}/subscriptions",
  // TM-108: expectedRevision is compare-and-set; repeated transitions return 409.
  "POST /subscription/subscriptions/{subscriptionId}/transitions",
  // TM-107: expectedRevision is compare-and-set; repeated revisions return 409.
  "POST /subscription/workspaces/{workspaceId}/active-students/{month}/revisions",
  // TM-108: invoice actions only accept PENDING; repeated payment/void returns 409.
  "POST /subscription/subscriptions/{subscriptionId}/invoices/{invoiceId}/payment",
  "POST /subscription/subscriptions/{subscriptionId}/invoices/{invoiceId}/void",
  // Guardian revocation retains history; a repeated transition returns 409.
  "POST /guardian-links/{linkId}/revoke",
  // Policy versions are unique; locked consent transitions reject repeats with 409.
  "POST /consent/policies",
  "POST /consent/policies/{id}/publish",
  "POST /consent/grants/{consentId}/withdraw",
  "POST /consent/grants/{consentId}/disputes",
  // Preview is read-only; join uses a unique student/class enrollment, without header-keyed replay.
  // CSV preview is read-only; import and acceptance deduplicate under the class lock.
  // Reissuing an expired invitation intentionally creates a new validity period.
  "POST /classrooms/{classroomId}/roster-imports/preview",
  "POST /classrooms/{classroomId}/roster-imports",
  "POST /classrooms/my-invitations/{invitationId}/accept",
  "POST /classrooms/join-preview",
  "POST /classrooms/join",
  // TM-41: class-row serialization and live-row uniqueness protect invitation retries.
  // Retries are safe by state: accept/revoke return existing state; duplicate invite/decline return 409.
  "POST /classrooms/{classroomId}/collaborators",
  "POST /classrooms/{classroomId}/collaborators/{collaboratorId}/revoke",
  "POST /classrooms/collaboration-invitations/{collaboratorId}/accept",
  "POST /classrooms/collaboration-invitations/{collaboratorId}/decline",
  // Controls are state-idempotent. Rotation intentionally issues a new code on every call.
  "POST /classrooms/{classroomId}/join-code/rotate",
  "POST /classrooms/{classroomId}/enrollments/{enrollmentId}/remove",
  "POST /classrooms/{classroomId}/enrollments/{enrollmentId}/restore",
  "POST /classrooms/my-enrollments/{enrollmentId}/withdraw",
  "POST /auth/login",
  "POST /auth/register",
  "POST /auth/email-verifications/confirm",
  "POST /auth/email-verifications/resend",
  "POST /auth/google",
  "POST /auth/authorization-codes",
  "POST /auth/token",
  "POST /auth/refresh",
  "POST /auth/logout",
  "POST /telemetry/batch",
]);
const methods = new Set(["get", "post", "put", "patch", "delete"]);

if (api.openapi !== "3.1.0") fail("OpenAPI version must be 3.1.0");
if (!api.servers?.some((server) => server.url === "/api/v1")) fail("Root server must be /api/v1");
if (JSON.stringify(api.security) !== JSON.stringify([{ BearerAuth: [] }]))
  fail("BearerAuth must be the global default");
const problem = api.components?.schemas?.Problem;
const requiredProblem = ["type", "title", "status", "code", "correlationId"];
for (const field of requiredProblem) {
  if (!problem?.required?.includes(field)) fail(`Problem schema must require ${field}`);
}
if (
  api.components?.responses?.Problem?.content?.["application/problem+json"]?.schema?.$ref !==
  "#/components/schemas/Problem"
)
  fail("Problem response must use application/problem+json");
if (api.components?.parameters?.IdempotencyKey?.required !== true)
  fail("Idempotency-Key parameter must be required");

const ids = new Set();
for (const [path, pathItem] of Object.entries(api.paths ?? {})) {
  for (const [method, operation] of Object.entries(pathItem)) {
    if (!methods.has(method)) continue;
    const label = `${method.toUpperCase()} ${path}`;
    if (!operation.operationId || ids.has(operation.operationId))
      fail(`${label}: missing/duplicate operationId`);
    ids.add(operation.operationId);
    const params = parameters(pathItem, operation);
    if (!hasParameter(params, "X-Correlation-Id", "header"))
      fail(`${label}: missing X-Correlation-Id request header`);
    if (publicPaths.has(label)) {
      if (JSON.stringify(operation.security) !== "[]")
        fail(`${label}: public endpoint must explicitly set security: []`);
    } else if (
      operation.security &&
      JSON.stringify(operation.security) !== JSON.stringify([{ BearerAuth: [] }])
    ) {
      fail(`${label}: unexpected security override`);
    }
    if (responseRef(operation.responses?.default) !== "Problem")
      fail(`${label}: default error response must reference Problem`);
    if (responseRef(operation.responses?.["400"]) !== "Problem")
      fail(`${label}: 400 response must reference Problem`);
    if (responseRef(operation.responses?.["422"]) !== "Problem")
      fail(`${label}: 422 validation response must reference Problem`);
    if (!Object.entries(operation.responses ?? {}).some(([status]) => /^2\d\d$/.test(status)))
      fail(`${label}: missing success response`);
    if (
      method === "post" &&
      !idempotencyExceptions.has(label) &&
      !hasParameter(params, "Idempotency-Key", "header")
    )
      fail(`${label}: missing Idempotency-Key`);
    if (method === "get" && responseRef(operation.responses?.["200"]) === "Page") {
      if (!hasParameter(params, "limit", "query") || !hasParameter(params, "cursor", "query"))
        fail(`${label}: paginated collection needs limit and cursor`);
    }
    for (const response of Object.values(operation.responses ?? {})) {
      const resolved = api.components.responses[responseRef(response)] ?? response;
      if (resolved.headers?.["X-Correlation-Id"]?.$ref !== "#/components/headers/CorrelationId")
        fail(`${label}: every response must return X-Correlation-Id`);
    }
  }
}

if (failures.length) {
  for (const message of failures) console.error(`ERROR ${message}`);
  process.exit(1);
}
console.log(`Validated REST conventions for ${ids.size} operations.`);
