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

Persistence uses JPA entities/repositories, including Hibernate JSON mapping for revision snapshots. Only the two atomic retry inserts use native queries through Spring Data JPA to preserve concurrent idempotency; application persistence does not use `JdbcTemplate`.

Every successful create/update writes a full `Question` revision in the same transaction as the current question and audit. The application service coordinates these writes through `QuestionStore`, `QuestionRevisionStore`, and `QuestionAuditStore`; the current-question adapter does not serialize or persist revision history. `Question` owns the shared visibility policy and the version/Ready/answer validation for publication. Membership/permission checks and transaction boundaries stay in application services. Answers, answer ordering, grading guide, concepts and provenance are preserved; aggregate statistics remain live and are excluded. Failed/stale writes leave no revision. `expectedVersion` is still mandatory for updates and stale writes return `QUESTION_VERSION_CONFLICT` (409).

`GET /api/v1/questions/{questionId}/versions/{version}` (`getQuestionRevision`) requires `CONTENT_READ`, active workspace authorization, and both current and historical visibility access. A question becoming shared does not expose its formerly private revisions. Missing/foreign-tenant/hidden revisions return `QUESTION_NOT_FOUND` (404) with the standard problem envelope. Teacher detail history provides a version viewer with loading/error states and immutable answer/grading content.

`QuestionSnapshotUseCase` is the server-side integration boundary for assessment/attempt modules. **Bank access and assessment access are separate**:

- `revision(tenant, questionId, version)` and `usage(tenant, questionId, version, page, size)` require current database-backed `CONTENT_READ` plus current and historical bank visibility. Sharing the current question never reveals old PRIVATE revisions to peers.
- `publish(tenant, authorizedAssessment, questionId, expectedVersion)` requires a PUBLISH capability matching the author's tenant/account, current bank `CONTENT_AUTHOR`, bank visibility and valid Ready answers/version. It pins the immutable version and returns only `PublishedQuestionReference`, not a grading snapshot. Private questions may be pinned by their author without changing visibility. A stale version or replacement pin returns `QUESTION_VERSION_CONFLICT`; invalid lifecycle returns `QUESTION_NOT_READY`.
- `contentForAttempt(authorizedAssessment, questionId)` requires CONTENT_FOR_ATTEMPT and returns an allow-list projection: stem, type, option labels/text, answer length and expected time. It never returns `correct`, `shortAnswer`, `gradingGuide`, source notes or author metadata.
- `gradingKey(authorizedAssessment, questionId)` requires GRADING_KEY and returns the answer key/rubric of the pinned version. Only authorized graders or the grading system may receive this capability. A student content capability cannot request the key.
- `recordAttempt(authorizedAssessment, questionId)` requires RECORD_ATTEMPT with a bound attempt ID; the assessment module must have verified that the attempt belongs to the assessment/workspace. Duplicate delivery is idempotent, conflicting assignment is rejected, and the first recording time is retained.

`AuthorizedAssessmentContext` is a trusted **in-process** capability (workspace, immutable assessment publication ID, principal, optional attempt ID, explicit scopes), issued only after the assessment service checks its own aggregate, fresh membership/enrollment, targets, window and role/system permissions. It must never be deserialized from a request/event, inferred from client booleans or accepted as a bearer token. Each call must receive freshly authorized context; QUESTIONBANK trusts the issuing module for those assessment checks and still scopes every lookup by workspace and assessment ID. Published reads/usage recording do not consult the original author or current bank visibility/CONTENT_AUTHOR. Therefore co-graders and system grading remain functional after the bank author leaves or visibility changes; revoking **assessment** access must stop issuance of the context.

There is no implemented assessment publish/attempt-start service in this repository yet. These are integration-tested application ports, not public endpoints accepting assessment/attempt IDs and grant flags. The downstream implementation must supply the real capability issuer and student/teacher authorization. Question imports must use `QuestionMetadataUseCase` for transactional revisions; no import implementation exists here yet. The bank UI explains that publishing a private version gives the assessment's graders access to that version while the bank question stays private. The future publish UI must repeat that notice at confirmation.

### Retention, deletion and traceability

`DELETE /api/v1/questions/{questionId}?expectedVersion=N` (`deleteQuestion`) requires current CONTENT_AUTHOR, original authorship and the matching current version. Only questions that have **never been published and have no attempt history** may be hard-deleted; their entire unpublished history/audit/answer data is removed transactionally. The UI has explicit confirmation, submitting and error states. Once any revision has been pinned, deleting the question returns `409 QUESTION_ALREADY_PUBLISHED` with guidance to archive. This applies even before the first attempt. Legacy statistic contributions also block deletion (`QUESTION_HAS_ATTEMPT_HISTORY`), including reversed/ineligible contributions with a current sample size of zero; missing historical version mappings are never invented. The service locks the tenant question to serialize deletion with publishing, and a database trigger protects against direct SQL deletion as well.

Migration `V202610170001__preserve_question_revisions.sql` backfills only the current question revision, without inventing older content/attempt history. Follow-up `V202610190001__align_question_publication_retention.sql` changes revision deletion to cascade **only as part of deleting an unpublished parent question**. Direct mutation/deletion of individual revisions remains forbidden; published references and usage remain append-only. Historical references still restrict parent deletion. The legacy contribution foreign key is restrictive as an additional safeguard. No old migration is edited. `recordedAt` is first usage-recording time; migrated usage receives migration time, not a reconstructed attempt timestamp.

`usage(...)` is a bank-authorized, tenant-scoped, paginated query port (page >= 0, size 1–100) returning question/version, assessment ID, attempt ID and recordedAt, plus total/hasNext. Sorting is stable by recordedAt then attemptId; an index on workspace/question/version/time/attempt supports lookup, and an index on publication workspace/question supports deletion checks. `usageForAssessment(authorizedAssessment, questionId, page, size)` requires a separate TRACE_USAGE scope and derives the pinned version from the authorized assessment. It returns only that assessment’s usage, so a grader cannot enumerate attempts in other assessments using the same question. TM-143 or the assessment story owns user-facing assessment/attempt labels and navigation; TM-48 deliberately introduces no UUID-only trace UI or query HTTP endpoint.

Workspace policy for this phase: **deactivate only; no hard-delete flow**. This change does not introduce a workspace-deletion endpoint or a speculative cleanup job. Workspace retention duration, anonymization/purge, legal holds and related recovery policies require a separate ticket and a product decision; no duration is invented here. Published-question guards also reject workspace cascade deletion when published content exists, but that is not a replacement for the future workspace lifecycle/retention implementation.

Assessment IDs identify immutable publications; future editable assessment revisions must use distinct publication IDs. Binary media stay in existing object storage; snapshot references do not copy binary objects or grant media access. Rollback must retain history tables, triggers and the new revision-write behavior; do not drop history to roll back application/UI changes. No restore endpoint is introduced.

### Acceptance demo and automated evidence

Run from `apps/core-service`:

```sh
./mvnw test -Dtest='Question*Tests,DatabaseMigrationTests'
```

`QuestionMetadataTests.teacherCanCreateSearchViewAndUpdateQuestionMetadata` creates a Ready MCQ, pins version 1 and records an attempt twice, changes the answer model to short answer version 2, reads the old revision through HTTP and resolves the pinned grading key through authorized assessment context. Expected: the original MCQ answer stays unchanged, the attempt still references version 1, and duplicate usage is stored once. It also verifies answer-free student content, authorized co-grading after the author is suspended, usage pagination/idempotency, and rejection of published revision/question deletion. A separate HTTP test verifies stale/foreign-tenant delete failures and cascading deletion of an unpublished multi-version question. The ownership test checks the historical endpoint's 404 problem response for a peer and keeps formerly private history hidden after sharing. Integration fixtures and persistence assertions use Spring Data JPA repositories, including mutation/delete checks that exercise database constraints. Only rollback fault injection uses native DDL through JPA in isolated transactions; the schema migration test uses JDBC for database catalog/Flyway metadata. Existing tests exercise concurrent stale writes, tenant isolation, validation and transaction rollback. `QuestionSnapshotTests` covers Ready/stale/permission and hidden-resource branches; `DatabaseMigrationTests` checks Flyway application and repeat validation.

For a UI demo: create a Ready question, edit its content/answer, open question detail history, and select each version. Expected: the new version shows the edit and the original retains its original answer. Loading, unavailable historical versions, and permission denial use explicit Vietnamese status/error text.

PO sign-off, CI links and PR review remain human workflow steps. No Jira update or PR is performed by this implementation.

Local verification on 2026-10-17: all 31 backend tests in the command above passed against PostgreSQL Testcontainers, with Spotless validation. All 10 question frontend tests passed; teacher-web lint, type-check and production build passed. Contract validation passed (23 REST examples, 2 implemented event contracts, event schemas and REST standards); changed web/contract/document files passed Prettier. The production build reports its existing bundle-size advisory. Full monorepo `make check`, hosted CI, browser E2E, restart rehearsal and PO sign-off were not run as part of this local verification.


SOLID review follow-up: separated current-question persistence from revision persistence/serialization (SRP), made the application workflow explicitly depend on the revision port (DIP), and centralized visibility/publication invariants in the domain. The existing cohesive ports do not require extra interfaces or inheritance for OCP/ISP/LSP. Regression coverage includes author/peer visibility for every visibility enum, revision writes at each successful version, rejected writes without history changes, and the existing PostgreSQL transaction-rollback and immutable-publication scenarios.


### Jira handoff — decisions from 2026-10-19

Copy these notes to TM-48 and link the implementation/migration/test evidence after review:

1. **B1/B2 — A:** assessment authorization governs published snapshots. Replace the old broad `published()` port with `contentForAttempt` / `gradingKey` and assessment-issued scoped context. Bank-history authorization remains separate. Downstream services must implement the real issuer; this contract is not evidence of an existing assessment operation.
2. **Private publication — A:** pinning deliberately grants the assessment's authorized readers/graders access to that exact version, without changing bank visibility. Add/reuse the publish confirmation text: “Người chấm của đề này sẽ xem được nội dung và đáp án phiên bản vX”. Bank detail already explains this; assessment publish confirmation belongs to its implementing story.
3. **B3 — question B / workspace A:** permit whole-question hard deletion only before any publication; otherwise archive. Workspace is deactivate-only in this phase. Create a separate workspace-retention ticket: define retention/legal holds, anonymization vs purge, scheduler/retries/audit, storage cleanup, and recovery/security tests. No retention duration has been accepted.
4. **AC2 — B:** TM-48 delivers query port + indexes + automated evidence. Add a downstream task to TM-143/the assessment story for permission-aware trace UI with meaningful assessment/attempt labels and pagination; do not claim that UI exists in TM-48.
5. **Private history:** preserve confidentiality of old PRIVATE revisions after sharing the current question.

These are the requester's implementation decisions, not a recorded PO acceptance/sign-off. No Jira issue, comment, ticket or status is changed automatically. Acceptance/CI links and the separate retention ticket ID must be attached by the project owner.

Verification on 2026-10-19 after the decision changes: `./mvnw clean spotless:check test -Dtest='Question*Tests,DatabaseMigrationTests'` passed **41 tests** against PostgreSQL Testcontainers (9 HTTP integration tests, 13 ownership/policy tests, 13 snapshot/projection tests, 2 answer-policy tests, 2 difficulty-policy tests, 2 migration tests). Question frontend Vitest passed **12 tests**. Teacher-web lint, type-check and production build passed; contract validation passed **25 REST examples**, 2 implemented event contracts and all event/REST schema checks. The production build retains its bundle-size advisory. Browser E2E, full monorepo `make check`, hosted CI and PO sign-off remain unverified locally.
