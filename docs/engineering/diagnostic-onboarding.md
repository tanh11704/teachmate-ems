# Optional late-join diagnostic — TM-138 (PARTIAL)

TM-138 was rechecked against Jira's 17 October 2026 requirements. Diagnostic is an optional teacher decision for a student joining a class that has already covered some concepts. It is never a join requirement, the only baseline source, or a mandatory personalization gate. Enrollment, class progress, diagnostic eligibility and student maturity are separate concepts.

## Implemented independently

The teacher portal provides classroom choices restricted to classes created by the current active teacher, a Ready multiple-choice question picker, explicit confirmation of taught concepts, a skip action, and loading/empty/error states. Skipping creates no record and makes no enrollment or ability change. Teachers can author missing questions in the existing question bank. Question count is chosen by the teacher; the limits of 12 scope concepts and 36 questions are request/storage bounds, not evidence sufficiency thresholds.

The assessment model preserves immutable question and answer-key snapshots, tenant ownership, server-side confirmation identity/time, creation idempotency and submission locking. The server validates that every confirmed concept has a selected question, that every selected question intersects the confirmed scope, and that questions are Ready, from the same workspace and subject, with exactly one correct multiple-choice answer. Snapshot concept mappings are restricted to the confirmed scope. No answer keys are returned to either portal.

Results report only observed counts (`samples`, `correct`) and question IDs to review for incorrect responses. These are observations from this assignment, not calibrated confidence, longitudinal mastery or a maturity transition. An unanswered assignment has zero observations and produces no weakness claim. The former `diagnostic-v1`, `n/(n+1)`, three-sample/75% thresholds, all-concept gate and `/personalized-generations` operation were removed from this uncommitted feature. No replacement evidence policy has been invented.

A teacher must have current `ASSESSMENT_MANAGE`, `CONTENT_READ` to assign, current `CLASSROOM_MANAGE`, an active `TEACHER` membership, and be the classroom's `created_by`. Workspace management alone does not confer access to another teacher's class. `ORG_OWNER`/`ORG_MANAGER` roles do not automatically make someone the responsible teacher. Co-teacher assignment remains outside TM-138. Student operations require current `ASSESSMENT_TAKE`, own assignment and live enrollment verification. Cross-tenant resources remain concealed. Suspended memberships lose access with existing tokens.

## Runtime limitation — no fabricated enrollment

This checkout does not implement TM-37 enrollment or TM-76 longitudinal evidence. It also has no ordinary assessment/attempt pipeline to demonstrate baseline accumulation or Common Benchmark assignment. Those stories are not implemented here.

`GET /api/v1/diagnostics/context` returns the authorized active classes and `assignmentAvailable: false`, `unavailableReason: ENROLLMENT_INTEGRATION_PENDING` while no `ClassroomEnrollmentQuery` implementation exists. The teacher portal displays the limitation and disables assignment; scope/question preparation and skipping remain available. This preparation is not a persisted assessment draft.

Even direct calls to assign or submit cannot bypass the missing enrollment integration. They return `503 application/problem+json` with `ENROLLMENT_INTEGRATION_PENDING` when the referenced scope is otherwise valid, instead of substituting workspace membership for enrollment. No production enrollment stub, fake active student, or permissive fallback is registered. Existing unscoped diagnostic rows are retained but excluded from this workflow; their class and taught scope cannot safely be inferred.

## API and persistence

All operations require authentication, `X-Tenant-Id` and live permission checks:

- `GET /api/v1/diagnostics/context`: responsible teacher's active classes and assignment availability.
- `GET /api/v1/diagnostics`: teacher sees diagnostics only in classes they manage; student sees only their own with verified active enrollment.
- `POST /api/v1/diagnostics`: `{ classroomId, studentEmail, subject, concepts, scopeConfirmed: true, questionIds }`, with UUID `Idempotency-Key`. The server supplies `teacherId`, `scopeConfirmedBy` and `scopeConfirmedAt`. Changed content with the same teacher/workspace/key returns 409.
- `POST /api/v1/diagnostics/{id}/submissions`: `{ answers: { questionId: optionKey } }`; complete valid responses only. Identical retries reuse the completed record; changed responses return 409.

The uncommitted creation migration is now `V202610170000__create_diagnostic_onboarding.sql`, with its SQL unchanged; its version was moved after the question-ownership migration introduced by develop to avoid a Flyway version collision. No migration from develop was modified. `V202610170001__scope_optional_diagnostics_to_classrooms.sql` adds classroom and confirmation metadata and permits teacher-selected nonempty snapshots with one or more questions. Legacy rows retain null scope metadata and remain inaccessible through the new workflow. No join hook or enrollment write is introduced. Both diagnostic migrations remain part of this uncommitted feature.

## Integration contracts still required

| Owner | Contract | Required behavior / remaining acceptance evidence |
| --- | --- | --- |
| TM-37 / CLASSROOM | `ClassroomEnrollmentQuery.isActive(TenantContext, classroomId, studentId)` | A production bean must query real current enrollment scoped to tenant, classroom and student. It must reject withdrawn/suspended/nonexistent enrollment and cross-tenant resources. Workspace membership is not proof. Register only when the query is backed by actual enrollment; do not return a constant. Join, retry, joinedAt, code/consent/capacity validation remain in TM-37. |
| TM-76 / evidence | Consume validated assessment/attempt outcomes, including optional diagnostic observations | Preserve workspace, classroom, student, assessment/attempt source ID, confirmed concept scope, confirmation actor/time, completion time and per-concept observed counts. Decide validity/quality/freshness and maturity under a PO + Research approved versioned policy. A raw submit is not automatically trusted baseline evidence. No sink/event integration is claimed here. |
| TM-59/TM-60/TM-139 | Publish/assignment/snapshot and ordinary assessment contracts | Common assessments must remain available independently of Diagnostic; define target, current enrollment, availability/deadline and snapshot ownership before connecting this feature. This separate diagnostic API is not a replacement for that contract. |
| TM-95/TM-96 | Personalization policy and selection | Evaluate evidence per student/concept from all valid assessment sources; use an appropriate common assessment for insufficient evidence. Do not require a diagnostic or restore unapproved numerical thresholds. No personalization endpoint is implemented here. |

## Acceptance status and validation

**PARTIAL — not ready to close TM-138.** AC1's real join → ordinary assessment → accumulated baseline flow, AC2's enrollment-backed assignment/submission, AC3's real per-concept policy/common-assessment fallback, and full AC4/AC5 journey evidence remain unaccepted. There is no claim that a mock or isolated unit test completes those flows.

Domain/application unit tests exercise real state transitions, confirmation/snapshot validation, observed-only results, request retries, foreign students/tenants, class authorization decisions, and explicit refusal when enrollment is unavailable. Unit mocks isolate ports; they are not acceptance evidence for TM-37/TM-76. The HTTP/PostgreSQL integration test uses actual registration, membership, classroom APIs and migrations to verify unavailable assignment, no diagnostic writes, same-workspace unrelated-teacher denial, cross-tenant denial and suspended membership. It intentionally does not fabricate an active enrollment or claim a successful assignment journey.

After the production enrollment query exists, add real enrollment-backed assignment/submission/restart/security tests. After the ordinary assessment/evidence contracts and approved policy exist, add Demo A, Demo B and the insufficient-evidence/common-assessment regression. PO sign-off, PR review and CI are still required before Done.

Validation on 17 October 2026: all 20 focused backend tests passed, including the HTTP/PostgreSQL Testcontainers integration test; all 28 web tests passed. All five portals passed lint, type-check and production build; repository-wide Prettier and Java Spotless checks passed. OpenAPI 0.9.0 validates 65 REST operations and 27 REST examples; two implemented event contracts and 36 event payload schemas validate. OpenAPI and event compatibility checks against develop passed. The PR records the full backend verification result; browser E2E, CI and PO acceptance are still separate requirements.

This feature was rebased onto `origin/develop` commit `f5d46c2`. Production and test Java declarations use explicit types, including try-with-resources; no `var` declarations remain in `apps/core-service/src`. The diagnostic question fixture matches the new question ownership/provenance fields.
