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

Every successful create/update writes a frozen question snapshot document in the same transaction as the current question and audit. The application service coordinates question writes with `QuestionHistoryRecorder`, which records revision/audit/deletion history through the respective output ports in the same mandatory transaction; the current-question adapter does not serialize or persist revision history. `Question` owns the shared visibility policy and the version/Ready/answer validation for publication. Membership/permission checks and transaction boundaries stay in application services. Answers, answer ordering, grading guide, concepts and provenance are preserved; aggregate statistics remain live and are excluded. Failed/stale writes leave no revision. `expectedVersion` is still mandatory for updates and stale writes return `QUESTION_VERSION_CONFLICT` (409).

`GET /api/v1/questions/{questionId}/versions/{version}` (`getQuestionRevision`) requires `CONTENT_READ`, active workspace authorization, and both current and historical visibility access. A question becoming shared does not expose its formerly private revisions. Missing/foreign-tenant/hidden revisions return `QUESTION_NOT_FOUND` (404) with the standard problem envelope. Teacher detail history provides a version viewer with loading/error states and immutable answer/grading content.

`QuestionSnapshotUseCase` is the server-side integration boundary for assessment/attempt modules. **Bank access and assessment access are separate**:

- `revision(tenant, questionId, version)` and `usage(tenant, questionId, version, page, size)` require current database-backed `CONTENT_READ` plus current and historical bank visibility. Sharing the current question never reveals old PRIVATE revisions to peers.
- `publish(tenant, assessmentId, questionId, expectedVersion)` first calls the independent assessment verifier with PUBLISH, then requires bank CONTENT_AUTHOR, visibility and valid Ready answers/version. It pins the immutable version and returns only `PublishedQuestionReference`. Private publication does not change bank visibility. Stale/replacement pins return QUESTION_VERSION_CONFLICT; invalid lifecycle returns QUESTION_NOT_READY.
- `contentForAttempt(tenant, assessmentId, attemptId, questionId)` requires verifier approval for CONTENT_FOR_ATTEMPT and the bound attempt ID. Its allow-list projection contains stem, type, option labels/text, answer length and expected time, without correctness, expected answer, rubric, source notes or author metadata.
- `gradingKey(tenant, assessmentId, questionId)` independently requests GRADING_KEY verification and returns only the pinned answer key/rubric. A student cannot upgrade its own permissions by constructing an object.
- `recordAttempt(tenant, assessmentId, attemptId, questionId)` independently requests RECORD_ATTEMPT verification. The verifier must check that the attempt belongs to the assessment/workspace and principal. Duplicate delivery remains idempotent and retains the first recording time.
- `usageForAssessment(tenant, assessmentId, questionId, page, size)` independently requests TRACE_USAGE verification and returns only the authorized assessment's usage for its pinned version.

The former public `AuthorizedAssessmentContext` and its caller-supplied permission set have been **removed**. Every published operation calls the out-port `AssessmentAccessVerifier.verify(tenant, assessmentId, attemptId, permission)` with its own fixed permission; callers supply identifiers, not grants. The assessment module must implement this verifier using its authoritative aggregate, fresh membership/enrollment, targets/window, bound-attempt and teacher/system access records. There is no permissive production stub: auto-configuration supplies a deny-all verifier when no implementation exists. Tests cover default denial for every purpose, replacement by a real verifier bean, and rejection of mismatched principal/workspace/attempt/purpose. The only grant registry is a test fixture under `src/test`, never shipped in production.

Published reads do not require the original author's bank membership/visibility, so independently authorized co-graders/system grading remain possible after the author leaves. Assessment access revocation must be enforced by the verifier on each call; no cached caller-generated capability is accepted.

There is no implemented assessment publish/attempt-start service in this repository yet. These are integration-tested application ports, not public endpoints accepting assessment/attempt IDs and grant flags. The downstream implementation must supply the authoritative AssessmentAccessVerifier and its student/teacher/system authorization tests before these operations become available. Question imports must use `QuestionMetadataUseCase` for transactional revisions; no import implementation exists here yet. The bank UI explains that publishing a private version gives the assessment's graders access to that version while the bank question stays private. The future publish UI must repeat that notice at confirmation.

### Retention, deletion and traceability

`DELETE /api/v1/questions/{questionId}?expectedVersion=N` (`deleteQuestion`) requires current CONTENT_AUTHOR, original authorship and the matching current version. Only questions that have **never been published and have no attempt history** may be hard-deleted; their unpublished revisions/audit/answer content is removed transactionally, while a separate minimal append-only deletion audit survives. The UI has explicit confirmation, submitting and error states. Once any revision has been pinned, deleting the question returns `409 QUESTION_ALREADY_PUBLISHED` with guidance to archive. This applies even before the first attempt. Legacy statistic contributions also block deletion (`QUESTION_HAS_ATTEMPT_HISTORY`), including reversed/ineligible contributions with a current sample size of zero; missing historical version mappings are never invented. The service locks the tenant question to serialize deletion with publishing, and a database trigger protects against direct SQL deletion as well.

Migration `V202610170001__preserve_question_revisions.sql` backfills only the current question revision, without inventing older content/attempt history. Follow-up `V202610190001__align_question_publication_retention.sql` changes revision deletion to cascade **only as part of deleting an unpublished parent question**. Direct mutation/deletion of individual revisions remains forbidden; published references and usage remain append-only. Historical references still restrict parent deletion. The legacy contribution foreign key is restrictive as an additional safeguard. No old migration is edited. `recordedAt` is first usage-recording time; migrated usage receives migration time, not a reconstructed attempt timestamp.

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

`QuestionMetadataTests.teacherCanCreateSearchViewAndUpdateQuestionMetadata` creates a Ready MCQ, pins version 1 and records an attempt twice, changes the answer model to short answer version 2, reads the old revision through HTTP and resolves the pinned grading key through independent assessment verification. Expected: the original MCQ answer stays unchanged, the attempt still references version 1, and duplicate usage is stored once. It also verifies answer-free student content, authorized co-grading after the author is suspended, usage pagination/idempotency, and rejection of published revision/question deletion. A separate HTTP test verifies stale/foreign-tenant delete failures and cascading deletion of an unpublished multi-version question. The ownership test checks the historical endpoint's 404 problem response for a peer and keeps formerly private history hidden after sharing. Integration fixtures and persistence assertions use Spring Data JPA repositories, including mutation/delete checks that exercise database constraints. Only rollback fault injection uses native DDL through JPA in isolated transactions; the schema migration test uses JDBC for database catalog/Flyway metadata. Existing tests exercise concurrent stale writes, tenant isolation, validation and transaction rollback. `QuestionSnapshotTests` covers Ready/stale/permission and hidden-resource branches; `DatabaseMigrationTests` checks Flyway application and repeat validation.

For a UI demo: create a Ready question, edit its content/answer, open question detail history, and select each version. Expected: the new version shows the edit and the original retains its original answer. Loading, unavailable historical versions, and permission denial use explicit Vietnamese status/error text.

PO sign-off, CI links and PR review remain human workflow steps. No Jira update or PR is performed by this implementation.

Local verification on 2026-10-17: all 31 backend tests in the command above passed against PostgreSQL Testcontainers, with Spotless validation. All 10 question frontend tests passed; teacher-web lint, type-check and production build passed. Contract validation passed (23 REST examples, 2 implemented event contracts, event schemas and REST standards); changed web/contract/document files passed Prettier. The production build reports its existing bundle-size advisory. Full monorepo `make check`, hosted CI, browser E2E, restart rehearsal and PO sign-off were not run as part of this local verification.


SOLID review follow-up: separated current-question persistence from revision persistence/serialization (SRP), made the application workflow explicitly depend on the revision port (DIP), and centralized visibility/publication invariants in the domain. The existing cohesive ports do not require extra interfaces or inheritance for OCP/ISP/LSP. Regression coverage includes author/peer visibility for every visibility enum, revision writes at each successful version, rejected writes without history changes, and the existing PostgreSQL transaction-rollback and immutable-publication scenarios.


### Jira handoff — decisions from 2026-10-19

Copy these notes to TM-48 and link the implementation/migration/test evidence after review:

1. **B1/B2 — A:** assessment authorization governs published snapshots. Replace the old broad `published()` port with `contentForAttempt` / `gradingKey` and independent AssessmentAccessVerifier checks. Bank-history authorization remains separate. Downstream services must implement the authoritative verifier; this contract is not evidence of an existing assessment operation.
2. **Private publication — A:** pinning deliberately grants the assessment's authorized readers/graders access to that exact version, without changing bank visibility. Add/reuse the publish confirmation text: “Người chấm của đề này sẽ xem được nội dung và đáp án phiên bản vX”. Bank detail already explains this; assessment publish confirmation belongs to its implementing story.
3. **B3 — question B / workspace A:** permit whole-question hard deletion only before any publication; otherwise archive. Workspace is deactivate-only in this phase. Create a separate workspace-retention ticket: define retention/legal holds, anonymization vs purge, scheduler/retries/audit, storage cleanup, and recovery/security tests. No retention duration has been accepted.
4. **AC2 — B:** TM-48 delivers query port + indexes + automated evidence. Add a downstream task to TM-143/the assessment story for permission-aware trace UI with meaningful assessment/attempt labels and pagination; do not claim that UI exists in TM-48.
5. **Private history:** preserve confidentiality of old PRIVATE revisions after sharing the current question.

These are the requester's implementation decisions, not a recorded PO acceptance/sign-off. No Jira issue, comment, ticket or status is changed automatically. Acceptance/CI links and the separate retention ticket ID must be attached by the project owner.

Verification on 2026-10-19 after the decision changes: `./mvnw clean spotless:check test -Dtest='Question*Tests,DatabaseMigrationTests'` passed **41 tests** against PostgreSQL Testcontainers (9 HTTP integration tests, 13 ownership/policy tests, 13 snapshot/projection tests, 2 answer-policy tests, 2 difficulty-policy tests, 2 migration tests). Question frontend Vitest passed **12 tests**. Teacher-web lint, type-check and production build passed; contract validation passed **25 REST examples**, 2 implemented event contracts and all event/REST schema checks. The production build retains its bundle-size advisory. Browser E2E, full monorepo `make check`, hosted CI and PO sign-off remain unverified locally.


Review handoff: B1/B2 uses the verifier option (b), not an ArchUnit-only guard on a public capability. B4/B5 uses a frozen versioned storage document, strict MapStruct mappings, a separate API view and real backfill compatibility coverage. B3 includes durable transactional deletion auditing, including direct-delete protection and rollback tests. The repeated revision/audit writes are centralized in QuestionHistoryRecorder, and JPA deletes the already-resolved question by ID. No Jira update or push is implied by this review correction; the prior push approval is still pending.

Review verification: the final `./mvnw clean spotless:check test -Dtest='Question*Tests,DatabaseMigrationTests'` run passed **48 tests** (10 HTTP integration, 13 ownership, 13 snapshot/projection, 4 schema/API/backfill compatibility, 2 default-verifier, 2 answer-policy, 2 difficulty-policy and 2 migration tests). This includes deny-all fallback/real-verifier replacement, rejection of another attempt ID, exact V1 golden JSON, real pre-TM48 backfill decoding, retained deletion actor/time/version/correlation, rejection of direct deletion without audit, and rollback/retry after a failed delete. Contract validation also passed all **25 REST examples**, 2 implemented event contracts and schema/REST standards. Frontend/browser E2E and hosted CI were not rerun for this backend-only review correction.
