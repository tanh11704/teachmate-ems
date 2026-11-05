# Question metadata

TM-47 cung cấp ngân hàng câu hỏi theo workspace để giáo viên lưu và tái sử dụng câu hỏi cùng metadata đáng tin cậy.

## Mô hình

Mỗi câu hỏi thuộc đúng một workspace và lưu:

- nội dung;
- loại câu hỏi và cấu hình đáp án theo cấu trúc thi tốt nghiệp THPT từ năm 2025;
- mức độ nhận thức do giáo viên xác định: `NHAN_BIET`, `THONG_HIEU`, `VAN_DUNG` hoặc `VAN_DUNG_CAO`;
- độ khó không được nhập thủ công; API dẫn xuất từ thống kê lượt làm hợp lệ và trả `INSUFFICIENT_DATA` trước khi đủ cỡ mẫu;
- thời gian làm dự kiến từ 10 đến 7.200 giây;
- nguồn tham khảo tùy chọn;
- tác giả được lấy tự động từ tài khoản xác thực;
- tối đa 12 khái niệm, mỗi khái niệm tối đa 120 ký tự.

Concept trong story này là tag metadata tự do. Việc liên kết câu hỏi với taxonomy chương trình học chuẩn thuộc phạm vi TM-45 để tránh buộc editor hiện tại vào một cấu trúc chương trình chưa hoàn thiện.

`cognitiveLevel` là mức độ theo ma trận đề THPT Việt Nam. Không lưu một trường difficulty do giáo viên tự đánh giá.

## Dạng câu hỏi và đáp án

- `MULTIPLE_CHOICE`: đúng bốn phương án A–D và đúng một đáp án đúng.
- `TRUE_FALSE`: đúng bốn ý A–D; mỗi ý có kết quả đúng hoặc sai.
- `SHORT_ANSWER`: phiếu trả lời có tối đa bốn ô, không bắt buộc sử dụng đủ bốn ô. Thí sinh điền từ trái sang phải và để trống các ô bên phải không dùng. Hệ thống nhận chữ số, tối đa một dấu phẩy thập phân và dấu trừ ở đầu; dấu phẩy và dấu trừ đều tính là một ký tự. Ví dụ `1`, `12`, `1,5` hoặc `-12` hợp lệ, còn `12,34` vượt quá bốn ô.
- `ESSAY`: dành cho Ngữ văn và các nội dung tự luận; bắt buộc có hướng dẫn chấm hoặc rubric.

Các rule trên nằm trong `QuestionAnswerPolicy`, được kiểm tra ở backend và database thay vì chỉ dựa vào UI. Theo cấu trúc chính thức, Ngữ văn thi tự luận trên giấy; Ngoại ngữ chỉ dùng trắc nghiệm nhiều lựa chọn; các môn trắc nghiệm còn lại có thể dùng tối đa ba dạng khách quan. Việc ràng buộc loại câu hỏi theo môn sẽ được áp dụng khi câu hỏi được liên kết với taxonomy môn học.

## QuestionDifficultyPolicyV1

- Chỉ contribution `FINALIZED` và hợp lệ mới được tính.
- `(attemptId, questionId)` là định danh duy nhất; `lastEventVersion` loại event trùng hoặc đến sai thứ tự.
- Dưới `30` mẫu: `INSUFFICIENT_DATA`.
- `correctRate < 0.40`: `HARD`.
- `0.40 <= correctRate <= 0.70`: `MEDIUM`.
- `correctRate > 0.70`: `EASY`.
- Raw statistics và contribution là source of truth; nhãn difficulty không được lưu trong `Question`.
- Các ngưỡng nằm dưới `teachmate.question.statistics`, có thể hiệu chỉnh mà không migrate dữ liệu.
- Reconciliation scheduler là luồng recovery, mặc định tắt; không có thao tác tính lại dành cho giáo viên.

## API và quyền

Các endpoint nằm dưới `/api/v1/questions`, đều yêu cầu bearer token và `X-Tenant-Id`:

- `GET /questions`: cần `CONTENT_READ`, hỗ trợ `q` và `cognitiveLevel`;
- `GET /questions/{questionId}`: cần `CONTENT_READ`;
- `POST /questions`: cần `CONTENT_AUTHOR`;
- `PATCH /questions/{questionId}`: cần `CONTENT_AUTHOR`;
- `DELETE /questions/{questionId}?expectedVersion=N`: cần `CONTENT_AUTHOR`, tác giả gốc và chưa có publication/lịch sử attempt.

Repository luôn lọc đồng thời `question_id` và `workspace_id`. Vì vậy một ID tồn tại ở workspace khác vẫn trả `404`, không làm lộ dữ liệu tenant. Author không xuất hiện trong request và không đổi khi chỉnh sửa.

### Ownership visibility and provenance (TM-141)

- `visibility` separates `PRIVATE`, `ORGANIZATION`, and `PLATFORM` content in search, the editor, and question details. New and migrated questions default to `PRIVATE`. Private questions are readable only by their author; other workspace members receive `404` for detail/audit and cannot find them in search. Only the original author with `CONTENT_AUTHOR` may edit a question. Organization and platform references are readable only when the caller's current, database-backed workspace permissions include `CONTENT_READ`.
- `LICENSED` is a reserved marketplace-managed classification, not a grant of ownership or visibility. Teacher APIs reject attempts to assign it, exclude it from normal search, and return `404` for direct detail/audit access. A future marketplace flow must verify server-side entitlement before exposing licensed content; UI state or workspace membership is never sufficient.
- `sourceDocument`, `sourceVersion`, `sourceExam`, and `importBatch` hold human-readable source references; `sourcePage` is a positive page number. The existing free-text `source` remains supported. `sourceVersion` identifies the source revision and is distinct from the question's edit version. Missing provenance is shown explicitly as undeclared rather than treated as verified.
- `version` starts at 1 and advances on each successful update. Update requests must send `expectedVersion`; after taking a tenant-scoped row lock the service rejects a stale version with `409 Conflict`. This prevents two tabs from silently overwriting one another. Failed or stale updates neither increment the version nor append audit. The metadata PATCH retains the existing full-form replacement semantics; an omitted visibility keeps its previous value.
- `GET /questions/{questionId}/audit` requires `CONTENT_READ` and the same visibility checks as details. History is newest first and includes actor, action, source fields, source version, page, visibility, question version, and UTC timestamp. Audit writes and question saves share one transaction. Existing questions receive one baseline record at migration; historical edits are not reconstructed. The audit remains metadata-only; TM-48 additionally stores full immutable content and grading revisions.

## Giao diện

Teacher web có route `/questions` với các trạng thái loading, empty, error và permission-aware. Giáo viên có thể lọc danh sách, xem toàn bộ metadata, tạo câu hỏi và chỉnh sửa câu hỏi. Thông báo lỗi backend bằng tiếng Việt được hiển thị qua API client chung.

Nội dung câu hỏi dùng Markdown kết hợp LaTeX và được xem trước bằng KaTeX. Giáo viên không cần nhớ cú pháp: MathLive cung cấp vùng soạn trực quan, bàn phím toán học và mẫu cho phân số, căn, lũy thừa, tích phân, tổng, giới hạn, hệ phương trình và ma trận. Mỗi lần xác nhận chèn một công thức inline hoặc riêng dòng tại con trỏ, vì vậy một câu có thể chứa nhiều công thức xen kẽ chữ và ảnh. HTML thô không được thực thi. Editor cho phép tải ảnh PNG/JPEG tối đa 15 MB; backend kiểm tra MIME type và chữ ký file, kiểm tra quyền `CONTENT_AUTHOR`, sau đó lưu object vào MinIO với purpose `QUESTION_CONTENT`.

## Kiểm thử

- Integration test kiểm tra create/search/detail/update, chuẩn hóa concept, tác giả tự động, validation và IDOR giữa hai workspace.
- Frontend unit test kiểm tra filter query, bearer token, tenant header và payload create/update.
- OpenAPI example liên kết trực tiếp từng operation với controller implementation.


## Immutable revisions and usage snapshots (TM-48)

Persistence uses JPA entities/repositories, including Hibernate JSON mapping for revision snapshots. Native queries through Spring Data JPA are limited to atomic retry inserts and checking legacy contribution history; application persistence does not use `JdbcTemplate`.

Every successful create/update/lifecycle transition writes a frozen question snapshot document in the same transaction as the current question and audit. The application service coordinates question writes with `QuestionHistoryRecorder`, which records revision/audit/deletion history through the respective output ports in the same mandatory transaction; the current-question adapter does not serialize or persist revision history. `Question` owns the shared visibility policy and the version/ownership-aware lifecycle/answer validation for publication. Membership/permission checks and transaction boundaries stay in application services. Answers, answer ordering, grading guide, concepts and provenance are preserved; aggregate statistics remain live and are excluded. Failed/stale writes leave no revision. `expectedVersion` is still mandatory for updates and stale writes return `QUESTION_VERSION_CONFLICT` (409).

`GET /api/v1/questions/{questionId}/versions/{version}` (`getQuestionRevision`) requires `CONTENT_READ`, active workspace authorization, and both current and historical visibility access. A question becoming shared does not expose its formerly private revisions. Missing/foreign-tenant/hidden revisions return `QUESTION_NOT_FOUND` (404) with the standard problem envelope. Teacher detail history provides a version viewer with loading/error states and immutable answer/grading content.

`QuestionSnapshotUseCase` is the server-side integration boundary for assessment/attempt modules. **Bank access and assessment access are separate**:

- `revision(tenant, questionId, version)` and `usage(tenant, questionId, version, page, size)` require current database-backed `CONTENT_READ` plus current and historical bank visibility. Sharing the current question never reveals old PRIVATE revisions to peers.
- `publish(tenant, assessmentId, questionId, expectedVersion)` first calls the independent assessment verifier with PUBLISH, then requires bank CONTENT_AUTHOR, visibility and distributable state (PRIVATE READY or ORGANIZATION/PLATFORM APPROVED), valid answers/version. It pins the immutable version and returns only `PublishedQuestionReference`. Private publication does not change bank visibility. Stale/replacement pins return QUESTION_VERSION_CONFLICT; invalid lifecycle returns QUESTION_NOT_READY.
- `contentForAttempt(tenant, assessmentId, attemptId, questionId)` requires verifier approval for CONTENT_FOR_ATTEMPT and the bound attempt ID. Its allow-list projection contains stem, type, option labels/text, answer length and expected time, without correctness, expected answer, rubric, source notes or author metadata.
- `gradingKey(tenant, assessmentId, questionId)` independently requests GRADING_KEY verification and returns only the pinned answer key/rubric. A student cannot upgrade its own permissions by constructing an object.
- `recordAttempt(tenant, assessmentId, attemptId, questionId)` independently requests RECORD_ATTEMPT verification. The verifier must check that the attempt belongs to the assessment/workspace and principal. Duplicate delivery remains idempotent and retains the first recording time.
- `usageForAssessment(tenant, assessmentId, questionId, page, size)` independently requests TRACE_USAGE verification and returns only the authorized assessment's usage for its pinned version.

The former public `AuthorizedAssessmentContext` and its caller-supplied permission set have been **removed**. Every published operation calls the out-port `AssessmentAccessVerifier.verify(tenant, assessmentId, attemptId, permission)` with its own fixed permission; callers supply identifiers, not grants. The assessment module must implement this verifier using its authoritative aggregate, fresh membership/enrollment, targets/window, bound-attempt and teacher/system access records. There is no permissive production stub: auto-configuration supplies a deny-all verifier when no implementation exists. Tests cover default denial for every purpose, replacement by a real verifier bean, and rejection of mismatched principal/workspace/attempt/purpose. The only grant registry is a test fixture under `src/test`, never shipped in production.

Published reads do not require the original author's bank membership/visibility, so independently authorized co-graders/system grading remain possible after the author leaves. Assessment access revocation must be enforced by the verifier on each call; no cached caller-generated capability is accepted.

There is no implemented assessment publish/attempt-start service in this repository yet. These are integration-tested application ports, not public endpoints accepting assessment/attempt IDs and grant flags. The downstream implementation must supply the authoritative AssessmentAccessVerifier and its student/teacher/system authorization tests before these operations become available. Question imports must use `QuestionMetadataUseCase` for transactional revisions; no import implementation exists here yet. The bank UI explains that publishing a private version gives the assessment's graders access to that version while the bank question stays private. The future publish UI must repeat that notice at confirmation.

### Retention, deletion and traceability

`DELETE /api/v1/questions/{questionId}?expectedVersion=N` (`deleteQuestion`) requires current CONTENT_AUTHOR, original authorship and the matching current version. Only questions that have **never been published and have no attempt history** may be hard-deleted; their unpublished revisions/audit/answer content is removed transactionally, while a separate minimal append-only deletion audit survives. The UI has explicit confirmation, submitting and error states. Once any revision has been pinned, deleting the question returns `409 QUESTION_ALREADY_PUBLISHED` with guidance to archive. This applies even before the first attempt. Legacy statistic contributions also block deletion (`QUESTION_HAS_ATTEMPT_HISTORY`), including reversed/ineligible contributions with a current sample size of zero; missing historical version mappings are never invented. The service locks the tenant question to serialize deletion with publishing, and a database trigger protects against direct SQL deletion as well.

Migration `V202610190000__preserve_question_revisions.sql` backfills only the current question revision, without inventing older content/attempt history. Follow-up `V202610190001__align_question_publication_retention.sql` changes revision deletion to cascade **only as part of deleting an unpublished parent question**. Direct mutation/deletion of individual revisions remains forbidden; published references and usage remain append-only. Historical references still restrict parent deletion. The legacy contribution foreign key is restrictive as an additional safeguard. No old migration is edited. `recordedAt` is first usage-recording time; migrated usage receives migration time, not a reconstructed attempt timestamp.

`usage(...)` is a bank-authorized, tenant-scoped, paginated query port (page >= 0, size 1–100) returning question/version, assessment ID, attempt ID and recordedAt, plus total/hasNext. Sorting is stable by recordedAt then attemptId; an index on workspace/question/version/time/attempt supports lookup, and an index on publication workspace/question supports deletion checks. `usageForAssessment(tenant, assessmentId, questionId, page, size)` requires separate TRACE_USAGE verifier approval and derives the pinned version from the authorized assessment. It returns only that assessment’s usage, so a grader cannot enumerate attempts in other assessments using the same question. TM-143 or the assessment story owns user-facing assessment/attempt labels and navigation; TM-48 deliberately introduces no UUID-only trace UI or query HTTP endpoint.

Workspace policy for this phase: **deactivate only; no hard-delete flow**. This change does not introduce a workspace-deletion endpoint or a speculative cleanup job. Workspace retention duration, anonymization/purge, legal holds and related recovery policies require a separate ticket and a product decision; no duration is invented here. Published-question guards also reject workspace cascade deletion when published content exists, but that is not a replacement for the future workspace lifecycle/retention implementation.

Assessment IDs identify immutable publications; future editable assessment revisions must use distinct publication IDs. Binary media stay in existing object storage; snapshot references do not copy binary objects or grant media access. Rollback must retain history tables, triggers and the new revision-write behavior; do not drop history to roll back application/UI changes. No restore endpoint is introduced.

### Snapshot schema/API compatibility (B4/B5 review)

Storage uses frozen `QuestionSnapshotDocument` V1 (`schemaVersion: 1`) and nested document answer records, with string enum names and explicit ISO UTC timestamp strings. `QuestionSnapshotMapper` uses MapStruct with unmapped source/target errors, so a domain field addition/rename requires an explicit mapping decision. `QuestionSnapshotCodec` owns a dedicated JSON mapper; web serializer configuration cannot silently rename persisted fields. Never evolve this frozen V1 record in place: introduce a new schema version/reader/upcaster and retain supported old readers.

Legacy V0 is explicitly defined as the pre-tag/backfill format with no schemaVersion. The codec upcasts its in-memory tree to V1, maps via the frozen document, and never rewrites immutable rows. Unknown/malformed versions fail closed. There is no direct Jackson deserialize/serialize of domain Question in the persistence adapter. The API controller maps the application result through MapStruct to a dedicated `QuestionRevisionView` (including its own nested answer DTO), preserving the existing API field shape without exposing the storage schema tag or the domain record.

`QuestionSnapshotCompatibilityTests` checks a frozen V1 golden file, rejects unknown/malformed/overflowing schema tags, locks the controller's DTO return type, and runs PostgreSQL/Flyway up to the pre-TM48 schema, inserts a real legacy MCQ with answers/concepts/provenance, then applies all later migrations. The resulting backfilled V0 revision remains readable for grading and safe student content through the current codec. JDBC is used only to seed/query that pre-entity schema evolution fixture, not for application persistence.

### Durable deletion audit (B3 review)

`V202610190002__retain_question_deletion_audit.sql` adds `question_deletions(question_id, workspace_id, actor_id, deleted_at, last_version, correlation_id)`. It intentionally has no cascading foreign keys to the deletable question/workspace/account, contains no question content/answers, and rejects mutation/deletion. `QuestionHistoryRecorder.deleted` appends the tombstone before the parent deletion in the same transaction. A database guard requires a matching question/workspace/version audit record for every parent delete, preventing a direct JPA/SQL bypass. Failing question deletion rolls the tombstone back; successful deletion retains actor/time/version/correlation after content is gone. Future approved retention/anonymization work must explicitly include this audit table.

Deployment/rollback: drain old delete writers or route DELETE only to the new application while applying this migration. An older writer that lacks the deletion audit will fail closed under the database guard; do not remove audit protections to make rollback deletion work. Read/create/update remain independent of an assessment verifier; published operations remain disabled until the authoritative module implements it. The UI's published flag/conditional hiding of Delete remains a non-blocking follow-up; server-side denial and archive guidance remain authoritative.

### Acceptance demo and automated evidence

Run from `apps/core-service`:

```sh
./mvnw test -Dtest='Question*Tests,DatabaseMigrationTests'
```

`QuestionMetadataTests.teacherCanCreateSearchViewAndUpdateQuestionMetadata` creates a Draft MCQ, transitions to Ready at version 2, pins version 2 and records an attempt twice, changes the answer model to short answer version 3, then archives at version 4, reads the old revision through HTTP and resolves the pinned grading key through independent assessment verification. Expected: the original MCQ answer stays unchanged, the attempt still references version 2, and duplicate usage is stored once. It also verifies answer-free student content, authorized co-grading after the author is suspended, usage pagination/idempotency, and rejection of published revision/question deletion. A separate HTTP test verifies stale/foreign-tenant delete failures and cascading deletion of an unpublished multi-version question. The ownership test checks the historical endpoint's 404 problem response for a peer and keeps formerly private history hidden after sharing. Integration fixtures and persistence assertions use Spring Data JPA repositories, including mutation/delete checks that exercise database constraints. Only rollback fault injection uses native DDL through JPA in isolated transactions; the schema migration test uses JDBC for database catalog/Flyway metadata. Existing tests exercise concurrent stale writes, tenant isolation, validation and transaction rollback. `QuestionSnapshotTests` covers Ready/stale/permission and hidden-resource branches; `DatabaseMigrationTests` checks Flyway application and repeat validation.

For a UI demo: create a Draft question, mark it Ready using the separate transition action, then edit its content/answer, open question detail history, and select each version. Expected: the new version shows the edit and the original retains its original answer. Loading, unavailable historical versions, and permission denial use explicit Vietnamese status/error text.

PO sign-off, CI links and PR review remain human workflow steps. No Jira update or PR is performed by this implementation.

Local verification on 2026-10-17: all 31 backend tests in the command above passed against PostgreSQL Testcontainers, with Spotless validation. All 10 question frontend tests passed; teacher-web lint, type-check and production build passed. Contract validation passed (23 REST examples, 2 implemented event contracts, event schemas and REST standards); changed web/contract/document files passed Prettier. The production build reports its existing bundle-size advisory. Full monorepo `make check`, hosted CI, browser E2E, restart rehearsal and PO sign-off were not run as part of this local verification.


SOLID review follow-up: separated current-question persistence from revision persistence/serialization (SRP), made the application workflow explicitly depend on the revision port (DIP), and centralized visibility/publication invariants in the domain. The existing cohesive ports do not require extra interfaces or inheritance for OCP/ISP/LSP. Regression coverage includes author/peer visibility for every visibility enum, revision writes at each successful version, rejected writes without history changes, and the existing PostgreSQL transaction-rollback and immutable-publication scenarios.


### Jira handoff — decisions from 2026-10-19

Copy these notes to TM-48 and link the implementation/migration/test evidence after review:

1. **B1/B2 — A:** assessment authorization governs published snapshots. Replace the old broad `published()` port with `contentForAttempt` / `gradingKey` and independent AssessmentAccessVerifier checks. Bank-history authorization remains separate. Downstream services must implement the authoritative verifier; this contract is not evidence of an existing assessment operation.
2. **Private publication — A:** pinning deliberately grants the assessment's authorized readers/graders access to that exact version, without changing bank visibility. Add/reuse the publish confirmation text: “Người chấm của đề này sẽ xem được nội dung và đáp án phiên bản vX”. The notice belongs to the assessment publish flow (TM-58); bank detail does not show an action that is not available there.
3. **B3 — question B / workspace A:** permit whole-question hard deletion only before any publication; otherwise archive. Workspace is deactivate-only in this phase. Create a separate workspace-retention ticket: define retention/legal holds, anonymization vs purge, scheduler/retries/audit, storage cleanup, and recovery/security tests. No retention duration has been accepted.
4. **AC2 — B:** TM-48 delivers query port + indexes + automated evidence. Add a downstream task to TM-143/the assessment story for permission-aware trace UI with meaningful assessment/attempt labels and pagination; do not claim that UI exists in TM-48.
5. **Private history:** preserve confidentiality of old PRIVATE revisions after sharing the current question.

These are the requester's implementation decisions, not a recorded PO acceptance/sign-off. No Jira issue, comment, ticket or status is changed automatically. Acceptance/CI links and the separate retention ticket ID must be attached by the project owner.

Verification on 2026-10-19 after the decision changes: `./mvnw clean spotless:check test -Dtest='Question*Tests,DatabaseMigrationTests'` passed **41 tests** against PostgreSQL Testcontainers (9 HTTP integration tests, 13 ownership/policy tests, 13 snapshot/projection tests, 2 answer-policy tests, 2 difficulty-policy tests, 2 migration tests). Question frontend Vitest passed **12 tests**. Teacher-web lint, type-check and production build passed; contract validation passed **25 REST examples**, 2 implemented event contracts and all event/REST schema checks. The production build retains its bundle-size advisory. Browser E2E, full monorepo `make check`, hosted CI and PO sign-off remain unverified locally.


Review handoff: B1/B2 uses the verifier option (b), not an ArchUnit-only guard on a public capability. B4/B5 uses a frozen versioned storage document, strict MapStruct mappings, a separate API view and real backfill compatibility coverage. B3 includes durable transactional deletion auditing, including direct-delete protection and rollback tests. The repeated revision/audit writes are centralized in QuestionHistoryRecorder, and JPA deletes the already-resolved question by ID. No Jira update or push is implied by this review correction; the prior push approval is still pending.

Review verification: the final `./mvnw clean spotless:check test -Dtest='Question*Tests,DatabaseMigrationTests'` run passed **48 tests** (10 HTTP integration, 13 ownership, 13 snapshot/projection, 4 schema/API/backfill compatibility, 2 default-verifier, 2 answer-policy, 2 difficulty-policy and 2 migration tests). This includes deny-all fallback/real-verifier replacement, rejection of another attempt ID, exact V1 golden JSON, real pre-TM48 backfill decoding, retained deletion actor/time/version/correlation, rejection of direct deletion without audit, and rollback/retry after a failed delete. Contract validation also passed all **25 REST examples**, 2 implemented event contracts and schema/REST standards. Frontend/browser E2E and hosted CI were not rerun for this backend-only review correction.


### Teacher UI review — TM-48

- Save errors (including validation field messages and revoked permissions) are rendered as an alert inside the editor. A version conflict fetches the authoritative tenant-scoped question, refreshes detail/list state, preserves the entire submitted draft and blocks saving until the teacher chooses a resolution. Failed refreshes offer retry. Closing and reopening after a successful refresh uses the new version.
- “Tải bản mới nhất” discards the draft explicitly. “Xem khác biệt rồi sửa lại” compares the original, the submitted draft and the latest version. Labels distinguish local, remote and overlapping edits. Applying the draft preserves remotely changed fields the teacher did not edit, uses the latest `expectedVersion` and still receives a conflict if another update wins. Overlapping edits explicitly prefer the teacher's draft; type and answer configuration are merged as one unit to preserve validation invariants. Form fields are locked during submission/conflict review to keep the comparison accurate.
- The editor explains that a save creates the next version while published assessments keep the previous one. Submitting an unchanged form closes the editor with a status message and sends no PATCH; API clients still use the existing update/version contract.
- Historical content opens directly under the selected revision, with its version, type, lifecycle and time. Current and historical answer configurations share Markdown/LaTeX rendering. A 404 says the version is unavailable to the caller (including PRIVATE history); a network error offers retry through the same version button.
- Destructive actions appear last in a danger area. A publication/attempt-history deletion refusal offers archive directly. Archive fetches fresh content before patching only lifecycle with its expected version; conflicts remain visible and retry fetches again. Success/no-op notices are shown inside the detail dialog while it is open; deletion notices appear on the page. Notices expire after six seconds and are cleared on the next edit. Escape, backdrop, close and cancel require confirmation for changed drafts; reverting all edits removes that confirmation. A terminal 403/404 from PATCH or during conflict recovery offers a readable, selectable draft export and explicit close/reload action rather than an endless retry. Modal keyboard focus is moved inside, trapped on Tab/Shift+Tab and restored to the originating card when it still exists.

Manual acceptance script: use two teacher tabs on the same question; save an answer change in tab A, then save a different draft in tab B. Confirm the modal shows v2 and keeps B's content; compare, explicitly keep the draft, then save v3. Repeat and choose reload instead, then close/reopen to verify the fresh version. Save without changes and verify there is no new revision. Open v1 and confirm math/options and its metadata; use a shared question with PRIVATE history to verify the unavailable message. Try deleting a published question and archive from the refusal; check a non-author cannot see editing/deletion actions. Use Tab/Shift+Tab/Escape to check focus. The actual assessment snapshot/grading invariants are covered by the backend integration tests; this UI regression suite mocks authenticated API responses but uses the real content editor and renderer; it is not browser E2E or PO sign-off.

Jira handoff addition: attach the UI test run and record acceptance of conflict recovery, no-op save, revision rendering/error wording, archive shortcut and focus behavior. Keep the private-publication disclosure in TM-58's publishing confirmation. Do not claim hosted CI, browser E2E or PO acceptance from the local test run.

Local UI verification on 2026-10-20: `pnpm test:web` passed **48 tests across 10 files**, including **31 question tests** (18 interactive UI scenarios, 10 API tests and 3 student-preview tests). `pnpm --filter @teachmate/teacher-web lint` and `pnpm --filter @teachmate/teacher-web build` (including TypeScript checking) passed. Changed files passed Prettier and `git diff --check`. The existing MathLive bundle-size advisory remains. UI alerts/conflict recovery also scroll into view and receive focus so long forms do not hide them above the current viewport. Logs for this local run: `/tmp/tm48-ui-web-tests.log`, `/tmp/tm48-ui-lint.log`, `/tmp/tm48-ui-build.log` and `/tmp/tm48-ui-format.log`; attach retained test artifacts when recording Jira/CI evidence.


UI review follow-up: success/no-op/archive notices live inside the open detail dialog with sticky positioning and `role="status"`; notices expire after six seconds. Dirty drafts require confirmation before Escape/backdrop/close/cancel discards them. Three-way comparison labels local/remote/overlapping edits; default reconciliation retains remote changes to untouched fields, while type/answers/rubric form one atomic configuration. Terminal 403/404 from PATCH or refresh offers a selectable draft export and an explicit close/reload action. A successfully loaded revision toggles closed on a second click; failed loads remain directly retryable.

Browser evidence (Chrome headless, real QuestionBank/content editor/MathLive, temporary fixture harness with mocked HTTP): raw LaTeX is unchanged after preview; unchanged save sends zero PATCH calls; the no-op status is visibly inside the dialog. MathLive receives focus, 18 Tab + 18 Shift+Tab remain within its formula dialog, and Escape closes only the formula composer while preserving the editor and content. Local artifacts: `/tmp/tm48-review-browser.log`, `/tmp/tm48-review-notice.png`, `/tmp/tm48-review-mathlive.png`. The harness/profile were temporary and were removed/stopped after verification. This is browser UI evidence with fixtures, not integrated backend E2E or PO sign-off.

Final UI review verification: `pnpm test:web` passed **59 tests in 10 files**, including **42 question tests** (29 real-editor interaction scenarios, 10 API tests and 3 previews). Teacher-web lint, production build/TypeScript, changed-file Prettier checks and `git diff --check` passed. New checks cover modal-local success/no-op/archive notices and expiry, three-way classification/reconciliation (including atomic type/answer changes), discard guards, terminal 403/404 copy/exit, revision collapse/direct error retry and unchanged LaTeX in the real editor. Logs: `/tmp/tm48-review-web-tests.log`, `/tmp/tm48-review-lint.log`, `/tmp/tm48-review-build.log`, `/tmp/tm48-review-format.log`. Jira handoff should attach these results plus the browser evidence above; hosted CI, integrated browser/backend E2E and PO acceptance are still separate gates.


Direct-save error correction: PATCH 403/404 now enters the same blocked, copyable-draft/explicit close-and-reload flow as a terminal conflict-refresh failure, without issuing another GET or retrying PATCH. Creation errors retain the create-form error flow. The discard prompt initially focuses “Tiếp tục sửa”; Escape followed by Enter resumes editing and retains the draft. Regression cases cover both direct PATCH statuses and the safe keyboard default in addition to the existing 409 → GET 403/404 cases.

Verification after the direct-save correction: `pnpm test:web` passed **62 tests in 10 files**, including the two direct PATCH 403/404 cases and Escape → Enter preservation. Teacher-web lint, build/TypeScript, changed-file Prettier and diff checks passed. Logs: `/tmp/tm48-direct-save-web-tests.log`, `/tmp/tm48-direct-save-lint.log`, `/tmp/tm48-direct-save-build.log`, `/tmp/tm48-direct-save-format.log`.


Develop integration: rebase preserves a linear TM-48 branch. OpenAPI is now 0.15.0 above develop's 0.14.0; all 56 REST examples and event compatibility checks pass. The new snapshot migration is numbered `V202610190000` so it does not collide with develop's existing assessment migration `V202610170001`, while still preceding the TM-48 retention/audit migrations. Its SQL is unchanged.


Post-rebase verification: the complete `make check` passed with Vitest limited to two local workers (`VITEST_MAX_THREADS=2 VITEST_MIN_THREADS=1 VITEST_MAX_FORKS=2 VITEST_MIN_FORKS=1`). Result: **141 web tests in 26 files**, **187 backend tests (zero failures/errors/skips)**, all five web builds/lint/type-check, Prettier, API/event validation, Spotless and Maven packaging. The initial unrestricted local web run hit 5-second timeouts; no timeout/assertion was relaxed. The first backend run exposed the Flyway version collision, fixed by the new migration number above; the final run used a clean backend build. Contract compatibility against `origin/develop` passes **56 REST examples and 4 event contracts**; event compatibility checks **38 payload schemas**. Both default and all-profile Compose configs pass using bootstrap-generated ignored local settings. Final gate log: `/tmp/tm48-pr-final-check.log`; compatibility logs: `/tmp/tm48-pr-contracts.log`, `/tmp/tm48-pr-events.log`; Compose logs: `/tmp/tm48-pr-compose-default.log`, `/tmp/tm48-pr-compose-all.log`. Hosted CI/review/PO sign-off remain to be attached to Jira after PR creation.


## Ownership-aware lifecycle (TM-49)

Quyết định review ngày 28/10/2026 được áp dụng trong phạm vi Story:

| Visibility | Chuyển trạng thái | Quyền |
| --- | --- | --- |
| PRIVATE | DRAFT → READY → ARCHIVED | Tác giả + CONTENT_AUTHOR |
| ORGANIZATION | DRAFT → REVIEW | Tác giả + CONTENT_AUTHOR |
| PLATFORM | DRAFT → REVIEW | Tác giả + CONTENT_AUTHOR + CONTENT_PUBLISH |
| ORGANIZATION / PLATFORM | REVIEW → APPROVED hoặc DRAFT | CONTENT_REVIEW; duyệt PLATFORM bắt buộc khác tác giả |
| ORGANIZATION | APPROVED → ARCHIVED | CONTENT_REVIEW |
| PLATFORM | APPROVED → ARCHIVED | CONTENT_PUBLISH |
| LICENSED | Không có | Luồng marketplace riêng |

Mọi thao tác cần membership hiện hành và CONTENT_READ. Không hỗ trợ chuyển no-op, khôi phục archive hay bỏ qua bước duyệt. ORGANIZATION dùng Review theo SRS và quyết định người review, thay cho giả định Ready của kế hoạch ban đầu. REVIEW→DRAFT là thao tác trả lại để tác giả sửa; APPROVED và ARCHIVED không tự lùi trạng thái khi lưu.

`POST /questions/{questionId}/lifecycle-transitions` nhận `targetLifecycle` và `expectedVersion` (>= 1), cùng tenant/correlation/idempotency headers theo chuẩn API. Thao tác khóa row theo workspace, kiểm tra quyền, tăng version và ghi revision bất biến + audit `TRANSITIONED` trong một transaction. Audit bổ sung `lifecycle`, `fromLifecycle`, `toLifecycle`; dòng cũ giữ null. Xung đột version/state trả 409, sai quyền trả 403, câu riêng bị che hoặc khác tenant trả 404.

READY/REVIEW yêu cầu môn khác “Chưa phân loại” (không phân biệt hoa thường) và ít nhất một concept. Thiếu metadata trả 422 `QUESTION_METADATA_INCOMPLETE`, liệt kê JSON pointers `/subject`, `/concepts`. Đáp án vẫn được kiểm tra khi lưu. Không thêm cognitiveLevel/source vào cổng metadata đã được PO chốt.

Tạo mới luôn DRAFT. `lifecycle` không được đưa vào SaveQuestionCommand/client; schema request giữ field deprecated để tương thích và server chỉ bỏ qua riêng field này. Field không khai báo khác bị từ chối với 400 INVALID_REQUEST. Lưu nội dung giữ trạng thái (TM-172), tăng version và lưu revision qua TM-48, nên sửa nội dung/đáp án READY không thay snapshot đề đã pin. READY không được mất metadata tối thiểu. ARCHIVED chỉ đọc và không được xóa qua API để giữ lịch sử. ORGANIZATION/PLATFORM trong REVIEW/APPROVED không được sửa hoặc xóa qua API; thay visibility sau DRAFT bị chặn để tránh vượt quy trình review. PLATFORM luôn cần CONTENT_PUBLISH khi tạo/lưu, kể cả khi visibility bị bỏ khỏi request nhưng giá trị hiện tại là PLATFORM.

`Question.distributable()` và `requirePublishableVersion` chặn phát hành mọi trạng thái trừ PRIVATE+READY hoặc ORGANIZATION/PLATFORM+APPROVED. Migration mới `V202610280002__add_question_lifecycle_transitions.sql` mở rộng enum/audit và cập nhật guard publication của TM-48. Không chỉnh migration cũ, không viết lại dữ liệu/revision/publication cũ. Legacy ORGANIZATION/PLATFORM+READY trở thành không phân phối được; PO đã chốt giữ dữ liệu và xử lý phục hồi trong công việc riêng trước rollout, không tự chuyển quyền sở hữu hoặc thêm audit giả.

Teacher detail có nút chuyển theo quyền, trạng thái pending/disabled, lỗi metadata dạng danh sách và audit chuyển trạng thái; editor không có dropdown lifecycle. PLATFORM chỉ hiện trong editor khi có CONTENT_PUBLISH hoặc khi đang là giá trị hiện tại. Ảnh demo thủ công: tạo PRIVATE DRAFT thiếu metadata và bấm Sẵn sàng để thấy hai lỗi; bổ sung metadata rồi chuyển READY, sửa đáp án và mở revision; dùng tác giả có CONTENT_PUBLISH gửi PLATFORM sang REVIEW, đăng nhập reviewer khác chỉ có CONTENT_REVIEW để duyệt; cuối cùng archive và xác nhận detail/history vẫn đọc được, Edit bị ẩn. Thời gian hiển thị Asia/Ho_Chi_Minh.

Giới hạn tích hợp còn kế thừa TM-48: production AssessmentAccessVerifier mặc định deny-all khi chưa có module assessment triển khai, nên publish/attempt là application ports được kiểm thử, chưa có màn hình phát hành đề thực tế. Cổng phân phối được tích hợp tại port hiện có; không bổ sung publish endpoint hoặc mock quyền sản xuất.


Bằng chứng local TM-49 ngày 28/10/2026 sau khi khởi chạy OrbStack: `QuestionMetadataTests`, `DatabaseMigrationTests` và `QuestionSnapshotCompatibilityTests` qua **21 ca**, xác nhận migration trên PostgreSQL 17, đọc snapshot legacy, quyền hiện hành, cổng metadata, audit/revision, concurrency và rollback. Lần chạy đầu phát hiện một assertion còn kỳ vọng snapshot version 1; đã sửa thành version 2 vì thao tác DRAFT → READY tạo revision riêng trước khi pin, giữ nguyên kiểm tra nội dung/đáp án bất biến.

Toàn bộ `make check` PASS: format, event/OpenAPI, lint/typecheck, **171 Vitest tests**, build cả năm web, Spotless và Maven verify/package với **337 backend tests**, không failure/error/skip. Nếu môi trường chặn Mockito self-attach, chạy Maven với Mockito javaagent tường minh qua Surefire argLine. `pnpm test:contracts` PASS với 61 REST examples và 4 event contracts. Compose config mặc định và toàn bộ profile PASS bằng `.env` fixture tạm đã xóa. Hosted CI, review và nghiệm thu PO vẫn là bước của người phụ trách sau bàn giao local.

Ảnh trong `.ui-evidence/tm-49-*.png` chụp production build teacher-web với session/API fixture tổng hợp: cổng metadata PRIVATE, reviewer khác tác giả cho PLATFORM trên desktop/mobile. Đây là bằng chứng render/interaction UI, không thay thế kiểm thử backend hoặc E2E với PostgreSQL thật.


### Quyết định PO sau code review TM-49

- ORGANIZATION APPROVED → ARCHIVED cần CONTENT_REVIEW trong workspace, không cần CONTENT_PUBLISH hoặc là tác giả. ORG_MANAGER/ORG_OWNER/REVIEWER có thể lưu trữ theo quyền hiện hành. Backend và UI áp dụng cùng quy tắc; integration test kiểm tra một peer TEACHER bị từ chối, sau khi thành ORG_MANAGER thì archive được với token đang dùng, đồng thời giữ revision/audit.
- ORGANIZATION được phép tự duyệt khi đủ CONTENT_REVIEW. Chỉ PLATFORM bắt buộc người duyệt khác tác giả; đây là quyết định có chủ đích của PO, không áp dụng four-eyes cho ORGANIZATION trong TM-49.
- Giữ nguyên legacy ORGANIZATION/PLATFORM+READY; phục hồi thuộc công việc riêng trước rollout. Không tự thêm READY → DRAFT, chuyển ownership hoặc tạo audit/revision giả trong TM-49. Đây là rủi ro rollout đã được PO chấp nhận hoãn xử lý trong Story này.

Nút lifecycle sau review có kiểu primary cho READY/APPROVED, hover/active/focus-visible, cursor và disabled states, nhãn “Đang chuyển…” cho mục tiêu đang gửi và thông báo thành công role=status. Mỗi câu hỏi có state riêng; hàng nút được ẩn khi không có transition. Ảnh bổ sung pending/success/archive/audit vẫn là fixture UI. Người review cần kiểm tra các trạng thái này với stack thật trước merge; `.ui-evidence/` chỉ là artifact local, không tự đưa vào commit.


Kiểm tra sau sửa code review: `make check` PASS với **338 backend tests** và **172 Vitest tests**, không failure/error/skip; bao gồm format, event/OpenAPI, lint/typecheck, build web, Spotless và Maven verify/package. Bộ mục tiêu `QuestionMetadataTests,QuestionOwnershipTests` PASS 36 ca; frontend questions PASS 57 ca; `pnpm test:contracts` PASS. Kết quả này ghi nhận lần kiểm tra trước khi áp dụng quyết định archive ORGANIZATION; quyền archive hiện đã được PO chốt như bảng trên.


Kiểm tra cuối sau quyết định PO về archive: `make check` PASS với **340 backend tests** và **173 Vitest tests**, không failure/error/skip. Bộ backend mục tiêu lifecycle/ownership/HTTP PASS 140 ca; contracts và Compose config mặc định/toàn bộ profile PASS. Regression mới xác nhận CONTENT_REVIEW archive ORGANIZATION mà không cần CONTENT_PUBLISH, author đơn thuần không đủ quyền, PLATFORM vẫn cần CONTENT_PUBLISH; audit/revision của câu đã archive được giữ nguyên. Ảnh fixture bổ sung reviewer archive ORGANIZATION và kết quả chỉ đọc nằm trong `.ui-evidence/`, không tự đưa vào commit. Không còn quyết định PO đang chờ trong TM-49; phục hồi dữ liệu legacy là công việc riêng trước rollout theo quyết định đã chốt.


Rebase trước PR: migration lifecycle dùng `V202610280002` để tránh trùng `V202610280001__add_assessment_type_owner_status.sql` mới trên develop. Chỉ đổi số migration của TM-49 chưa merge; không sửa migration assessment hoặc dữ liệu lịch sử.


Kiểm tra sau rebase lên develop `9baa1c6`: từ build sạch, `make check` PASS với **349 backend tests** và **210 Vitest tests**, không failure/error/skip; toàn bộ lint/typecheck, web builds, API/event validation, Spotless và Maven verify/package đều qua. `pnpm test:contracts` PASS 61 REST examples và 4 event contracts. Collision Flyway phát hiện ở lần chạy đầu đã được xử lý bằng số migration TM-49 mới như trên.
