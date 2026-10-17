# Optional late-join diagnostic — TM-138 (PARTIAL)

TM-138 was rechecked against Jira's 17 October 2026 requirements. Diagnostic is an optional teacher decision for a student joining a class that has already covered some concepts. It is never a join requirement, the only baseline source, or a mandatory personalization gate. Enrollment, class progress, diagnostic eligibility and student maturity are separate concepts.

## Implemented independently

The teacher portal provides classroom choices restricted to classes created by the current active teacher, a Ready multiple-choice question picker, explicit confirmation of taught concepts, a skip action, and loading/empty/error states. Skipping creates no record and makes no enrollment or ability change. Teachers can author missing questions in the existing question bank. Question count is chosen by the teacher; the limits of 12 scope concepts and 36 questions are request/storage bounds, not evidence sufficiency thresholds.

The assessment model preserves immutable question and answer-key snapshots, tenant ownership, server-side confirmation identity/time, creation idempotency and submission locking. The server validates that every confirmed concept has a selected question, that every selected question intersects the confirmed scope, and that questions are Ready, from the same workspace and subject, with exactly one correct multiple-choice answer. Snapshot concept mappings are restricted to the confirmed scope. No answer keys are returned to either portal.

Results report only observed counts (`samples`, `correct`) and question IDs to review for incorrect responses. These are observations from this assignment, not calibrated confidence, longitudinal mastery or a maturity transition. An unanswered assignment has zero observations and produces no weakness claim. The former `diagnostic-v1`, `n/(n+1)`, three-sample/75% thresholds, all-concept gate and `/personalized-generations` operation were removed from this feature branch. No replacement evidence policy has been invented.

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

The creation migration is `V202610170000__create_diagnostic_onboarding.sql`, with its SQL unchanged; its version was moved after the question-ownership migration introduced by develop to avoid a Flyway version collision. No migration from develop was modified. `V202610170001__scope_optional_diagnostics_to_classrooms.sql` adds classroom and confirmation metadata and permits teacher-selected nonempty snapshots with one or more questions. Legacy rows retain null scope metadata and remain inaccessible through the new workflow. No join hook or enrollment write is introduced. Both diagnostic migrations are introduced by this feature branch.

## Agreed integration design — scope of TM-138

The design below records the agreed direction for integrating TM-138. Shared assessment authoring, blueprint selection, draft/preview/publish, assignment and evidence processing remain owned by their respective stories. This section is a design contract, not a claim that new endpoints, DTOs, states or event producers are implemented. The executable OpenAPI 0.9.0 contract and current `/diagnostics` runtime behavior remain unchanged by this documentation update.

Source requirements: [SRS FR-AS-01–05 and FR-AS-07–09](../product/software-requirements.md#assessment--cbt), [enrollment/baseline MVP](../product/software-requirements.md#enrollment-baseline-và-cold-start--phạm-vi-mvp), and [event/API architecture](../architecture/data-event-api.md). The implementation order is a delivery proposal, not an additional SRS requirement or approval of D13.

### Independent authoring dimensions

| Dimension | Meaning for integration |
| --- | --- |
| Assessment kind | Diagnostic, quiz, homework, mock exam and other supported kinds describe what the assessment is used for. TM-138 requests an optional late-join Diagnostic. |
| Evaluation mode | Common Benchmark uses the same standard snapshot for the comparison cohort; Personalized Improvement may vary per learner/concept only under an approved evidence policy. A manually chosen, fixed diagnostic is not automatically declared an equivalent cohort benchmark. Mode mapping belongs to the shared assessment contract/TM-139. |
| Assembly method | Manual selection and blueprint selection both produce a draft for the same preview/validation/publish lifecycle. Neither method, by itself, establishes personalization eligibility. |

For a late-joining student, the teacher selects a class they manage, an enrolled student, the purpose/name/duration, and confirms concepts already taught. The teacher can create a draft manually, use blueprint selection when available, or select an existing published assessment whose immutable assessed scope matches the confirmed scope. Skipping creates no diagnostic or assignment, does not record failure/weakness, and leaves enrollment/common-assessment eligibility independent.

```mermaid
flowchart TD
    A[Teacher considers optional late-join assessment] --> B{Assign supplemental assessment?}
    B -->|Skip| C[Continue enrollment and ordinary assessments]
    B -->|Yes| D[Choose class and target; confirm taught scope]
    D --> E[Select questions manually or by blueprint]
    E --> F[Shared draft and preview]
    F --> G[Teacher confirms current revision]
    G --> H[Publish immutable snapshot]
    H --> I[Validate live enrollment, target and availability; assign]
    I --> J[Attempt and scoped observed results]
    J --> K[Evidence quality and maturity policy owned by TM-76]
```

Published-assessment reuse enters at the assignment step after scope and access checks; it does not edit the existing snapshot. A failed optional assessment operation cannot roll back enrollment or make ordinary assessments depend on Diagnostic.

### Boundary payloads and ownership

The following field names define integration requirements for refinement. They are not additional request fields accepted by today's `/diagnostics` controller. Shared owners must map them to versioned OpenAPI/AsyncAPI DTOs, operation IDs and implementation references before the paths are enabled.

| Boundary | Required input / authoritative result | Invariants |
| --- | --- | --- |
| TM-138 → shared authoring | `classroomId`, selected target student reference, `assessmentKind: DIAGNOSTIC`, `name`, `durationSeconds`, `assemblyMethod`, confirmed `concepts`; manual `questionRefs` or blueprint `cells` | Server derives workspace/caller from authenticated `TenantContext`; validates responsible-teacher relation and actual resources. Duration is positive; concrete limits and shared enum mappings belong to authoring refinement. No browser-provided owner, maturity or eligibility is trusted. |
| Authoring → preview | `draftId`, `draftRevision`, ordered question/version references, assessed concept mappings, blueprint coverage, estimated duration and validation findings | Teacher can inspect answer keys only with authoring access. Estimated duration from question metadata is distinct from the configured time limit. Preview binds to the exact draft, scope, target and policy revisions used for validation. |
| Teacher confirmation → publish | `draftId`, `expectedDraftRevision`, confirmation of the current preview and taught scope | Server persists `scopeConfirmedBy`, `scopeConfirmedAt` and the scope/revision binding. Editing scope, questions, answers, matrix, duration or target invalidates the previous preview/confirmation. Stale revisions conflict; they cannot publish a different draft silently. |
| Publish → TM-138 / assignment | `assessmentId`, immutable `snapshotId`, `snapshotVersion`, kind and explicit assessed scope, ordered question/version references, content/options/answer and scoring metadata | Publication creates no learner assignment by itself. Answer keys stay in the server/authorized teacher representation; student delivery redacts them. Changing a published assessment creates a new draft/version; existing assignments keep their original snapshot. |
| TM-138 → shared assignment | `classroomId`, `studentId`, published assessment/snapshot/version reference, confirmed taught-scope reference, `availableFrom`, `deadline`, idempotency key | Shared assignment reloads authoritative snapshot and confirmation data; checks teacher access, active enrollment, target membership, subject/scope match and server-time availability. A supplied snapshot ID is a reference to verify, not trusted content. Join never grants access to all past assignments or reopens an expired one. |
| Attempt/scoring → TM-76 | Workspace/classroom/student, assessment/snapshot/version, assignment/attempt IDs, assessment kind, assessed concept observations, confirmed scope provenance, completion time and scoring revision | Accept only validated outcomes under the evidence owner's quality/freshness policy. Diagnostic is one source alongside ordinary assessments. Submission and a low score do not themselves establish sufficient evidence, mastery, weakness or maturity. |

Concept references must resolve within the authoritative workspace/subject taxonomy. The current adapter uses exact concept names; it must not fabricate global concept IDs or imply that a curriculum graph/class-scheduling module exists. A question's tags are not proof that the class has taught that content. The shared snapshot must make assessed concepts explicit and validate them against the confirmed taught scope; additional bank tags cannot silently expand the diagnostic scope or be hidden to claim scope validity.

The target must be identified before asserting compliance with learner-specific repetition/exposure rules. Assignment and attempt start must recheck live access and relevant policies; a valid preview is not a permanent access grant. Availability/deadline and the configured duration are separate constraints, enforced by the server. Same scoped idempotency key and payload reuse the same resource; changed payload with the same key conflicts. Enrollment is never modified by these operations.

### Blueprint selection contract for later integration

Blueprint selection is an assembly capability of shared authoring, not an LLM dependency or an evidence policy in TM-138. Each cell specifies the concept, `cognitiveLevel`, question type, requested count and any explicit empirical-difficulty constraint. Counts are teacher-requested composition, not sample sufficiency thresholds. NB/TH/VD/VDC map to the existing `NHAN_BIET`/`THONG_HIEU`/`VAN_DUNG`/`VAN_DUNG_CAO` values; empirical `difficulty` remains a separate axis.

The selector must:

1. Resolve only bank resources the workspace/caller is actually entitled to use, including ownership/visibility/license checks server-side. Current support remains private/organization content; this contract does not claim platform/licensed content is implemented.
2. Filter by subject, assessed scope, cognitive level, question type, publishable lifecycle, valid answer/scoring data, and configured repetition/exposure constraints.
3. Select without duplicate question IDs across cells. Reusing a question across learner attempts is separate from duplicating it inside one paper. Record how multi-concept questions satisfy cells so one item does not accidentally fulfill multiple requested slots. Shared selection must report whether a complete feasible selection exists, rather than mistake a greedy choice failure for a true shortage.
4. Return either a complete draft with cell-to-question/version allocation or per-cell shortages (`concept`, `cognitiveLevel`, question type, `required`, `eligible`, `missing`). Counts must refer only to usable candidates and must not reveal another owner's private inventory. Do not silently substitute another concept, cognitive level, difficulty or question type to fill a deficit.
5. Retain selection provenance, including selector version, applicable policy versions, question versions and a seed if randomized. Reproduction must use the same candidate versions; a seed alone cannot reproduce a changed bank. Preview replacements must preserve required coverage or require an explicit blueprint revision and fresh validation/confirmation.

`cognitiveLevel` is teacher-declared. `QuestionDifficultyPolicyV1` uses its configured minimum sample size (currently 30 valid samples in the repository configuration); below it, difficulty remains `INSUFFICIENT_DATA`. A cell explicitly requesting EASY/MEDIUM/HARD cannot be filled by reclassifying unknown items. If no empirical-difficulty restriction was requested, valid unknown-difficulty items can satisfy the other constraints and remain labeled unknown. These item-statistics rules do not approve Student Twin maturity/personalization thresholds under D13.

### Failure and fallback contract

The HTTP outcomes below are integration requirements, not newly implemented error codes. Stable error names and JSON Pointers must be registered with the shared OpenAPI operations when implemented. Errors use the repository's `application/problem+json` shape with code/correlation ID, field details for 422, and no answer keys or private bank data.

| Condition | Required outcome |
| --- | --- |
| Empty/unconfirmed taught scope, uncovered required cell, invalid count or out-of-scope selected item | 422 with actionable scope/cell findings; no published empty/incomplete diagnostic. Teacher can correct or skip; enrollment/common assessments remain independent. |
| Not enough usable questions for a matrix | 422 with per-cell shortage details. No silent relaxation, automatic publication or empty assignment. |
| Missing answer/scoring information or non-publishable question | Reject publication with 422 findings. A question appearing in preview does not waive this check. |
| Unauthorized classroom, student, question, snapshot or assignment | Current permission/membership/ownership checks; 403 or concealed 404 as appropriate. Another teacher's workspace permission alone does not grant class responsibility. |
| Stale draft/confirmation revision, incompatible snapshot reference, changed idempotent payload, or request to mutate a published snapshot | 409; reload/revalidate or fork a new draft/version. Existing learner snapshots stay intact. |
| Enrollment or required repetition-history integration unavailable | Explicit 503, with no assumption that the student is enrolled or the question is unseen. Current runtime uses `ENROLLMENT_INTEGRATION_PENDING`; a real integration must replace absence, not mask it. |
| Inactive enrollment, excluded target or unavailable/expired assignment | Deny the relevant assignment/open operation according to its state/access contract; never auto-enroll, backfill all historical assignments or extend the deadline. |
| Personalization policy pending or insufficient evidence for some concepts | Explain the per-concept reason in preview and offer a suitable common assessment for those concepts. Require teacher review before publish/assign. Do not require Diagnostic, make up mastery/confidence, or label the fallback as personalized or as an equivalent cohort benchmark without the shared-snapshot conditions. |
| No suitable common fallback exists | Report that a teacher must choose/create a suitable ordinary assessment. Do not invent an assignment, claim a successful fallback, or block enrollment. |

The future evidence integration must preserve attempt/scoring provenance, handle duplicate delivery and regrading without double-counting outcomes, and follow the existing outbox/envelope rules if transported as events. No new event producer or trusted-baseline projection is registered in this PR. Common assessment outcomes must reach the same evidence quality path as optional diagnostic outcomes.

### Delivery and acceptance boundary

Manual draft/preview/publish is the first proposed delivery slice. Blueprint selection later reuses that lifecycle. Student Twin/IRT/adaptive selection follows approved evidence policy and sufficient real data; AI authoring, if introduced, requires content review before bank admission or publication. These are proposed slices, not additional hard blockers or an implementation commitment inside TM-138.

PR #31 keeps only the independent TM-138 implementation and this integration design. It does not implement the shared authoring lifecycle or blueprint selector. `/api/v1/assessments` currently contains the skeleton operation `createAssessment`; its existence is not evidence of a working authoring workflow. Today's direct `/diagnostics` assignment/snapshot representation is a partial adapter, not the final shared workflow. Migration/reuse of those snapshots and references, operation IDs, versioning, permission mappings and rollback/compatibility must be agreed with shared owners before replacing the adapter. Existing snapshots/attempts must retain their identities and immutable contents; no destructive conversion is assumed.

## Integration contracts still required

| Owner | Contract | Required behavior / remaining acceptance evidence |
| --- | --- | --- |
| ASSESSMENT / shared authoring and blueprint | Manual/blueprint → draft revision → preview/validation → teacher confirmation → immutable publication | Use the shared lifecycle and boundary requirements above. The existing `createAssessment` skeleton does not implement these capabilities. Map concrete owner stories and operation IDs during refinement; TM-138 does not implement them here. |
| TM-37 / CLASSROOM | `ClassroomEnrollmentQuery.isActive(TenantContext, classroomId, studentId)` | A production bean must query real current enrollment scoped to tenant, classroom and student. It must reject withdrawn/suspended/nonexistent enrollment and cross-tenant resources. Workspace membership is not proof. Register only when the query is backed by actual enrollment; do not return a constant. Join, retry, joinedAt, code/consent/capacity validation remain in TM-37. |
| TM-76 / evidence | Consume validated assessment/attempt outcomes, including optional diagnostic observations | Preserve workspace, classroom, student, assessment/attempt source ID, confirmed concept scope, confirmation actor/time, completion time and per-concept observed counts. Decide validity/quality/freshness and maturity under a PO + Research approved versioned policy. A raw submit is not automatically trusted baseline evidence. No sink/event integration is claimed here. |
| TM-59/TM-60/TM-139 | Publish/assignment/snapshot and ordinary assessment contracts | Common assessments must remain available independently of Diagnostic; define target, current enrollment, availability/deadline and snapshot ownership before connecting this feature. This separate diagnostic API is not a replacement for that contract. |
| TM-95/TM-96 | Personalization policy and selection | Evaluate evidence per student/concept from all valid assessment sources; use an appropriate common assessment for insufficient evidence. Do not require a diagnostic or restore unapproved numerical thresholds. No personalization endpoint is implemented here. |

## Acceptance status and validation

**PARTIAL — not ready to close TM-138.** The integration design is documented; shared authoring/blueprint/publish/assignment and evidence capabilities are not implemented or accepted by this update. AC1's real join → ordinary assessment → accumulated baseline flow, AC2's enrollment-backed assignment/submission, AC3's real per-concept policy/common-assessment fallback, and full AC4/AC5 journey evidence remain unaccepted. There is no claim that a mock or isolated unit test completes those flows.

Domain/application unit tests exercise real state transitions, confirmation/snapshot validation, observed-only results, request retries, foreign students/tenants, class authorization decisions, and explicit refusal when enrollment is unavailable. Unit mocks isolate ports; they are not acceptance evidence for TM-37/TM-76. The HTTP/PostgreSQL integration test uses actual registration, membership, classroom APIs and migrations to verify unavailable assignment, no diagnostic writes, same-workspace unrelated-teacher denial, cross-tenant denial and suspended membership. It intentionally does not fabricate an active enrollment or claim a successful assignment journey.

After the production enrollment query exists, add real enrollment-backed assignment/submission/restart/security tests. After the ordinary assessment/evidence contracts and approved policy exist, add Demo A, Demo B and the insufficient-evidence/common-assessment regression. PO sign-off, PR review and CI are still required before Done.

Validation on 17 October 2026: all 20 focused backend tests passed, including the HTTP/PostgreSQL Testcontainers integration test; all 28 web tests passed. All five portals passed lint, type-check and production build; repository-wide Prettier and Java Spotless checks passed. OpenAPI 0.9.0 validates 65 REST operations and 27 REST examples; two implemented event contracts and 36 event payload schemas validate. OpenAPI and event compatibility checks against develop passed. The PR records the full backend verification result; browser E2E, CI and PO acceptance are still separate requirements.

This feature was rebased onto `origin/develop` commit `f5d46c2`. Production and test Java declarations use explicit types, including try-with-resources; no `var` declarations remain in `apps/core-service/src`. The diagnostic question fixture matches the new question ownership/provenance fields.
