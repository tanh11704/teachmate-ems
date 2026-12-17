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
- tối đa 12 concept trong chương trình, trong đó tối đa một concept chính.

Câu hỏi gắn concept qua `questionbank.question_concept_mappings`, có PK `(question_id, concept_id)` và FK `NO ACTION` tới `curriculum.concepts`. Mỗi câu hỏi có tối đa 12 mapping, tối đa một mapping chính. Field `concepts` (tag tự do) đã deprecated; giao diện chỉ còn đọc tag cũ, không nhập tag mới.

`cognitiveLevel` là mức độ theo ma trận đề THPT Việt Nam. Không lưu một trường difficulty do giáo viên tự đánh giá.

## Concept mapping (TM-45)

- `conceptIds` là danh sách UUID không trùng, tối đa 12; `primaryConceptId` tùy chọn, phải thuộc danh sách này. Response `conceptMappings` mang ID, dấu chính, nhãn/đường dẫn, nguồn và `selectable`.
- Gắn mới chỉ nhận concept `ACTIVE` của workspace thuộc môn `ACTIVE`, hoặc concept `ACTIVE` trong bản phát hành nền tảng mới nhất. Concept ngoài workspace hiện tại và nguồn nền tảng bị từ chối.
- Gửi `conceptIds` thay toàn bộ mapping (kể cả `[]`) và gỡ tag cũ; lúc đó `concepts` phải là `[]`. Không gửi `conceptIds` thì giữ mapping hiện có. Mapping tới concept bị ẩn sau khi gắn vẫn được giữ khi lưu, nhưng không gắn mới được.
- Lựa chọn không hợp lệ trả 422 `QUESTION_CONCEPT_INVALID`, với JSON pointers `/conceptIds/{i}`, `/primaryConceptId`, `/concepts` để chỉ ra mục cần sửa.
- `GET /questions?conceptId=<uuid>` lọc theo mapping chính hoặc phụ, kể cả concept đã ẩn; kết hợp AND với các bộ lọc khác. Tham số lọc tag chữ `concept` đã deprecated.
- Snapshot revision V2 chụp ID, dấu chính, tên concept, đường dẫn Môn › Chương › Bài và nguồn. Nhãn lịch sử không đổi theo cây hiện tại.
- Migration chuyển tag khớp duy nhất với tên concept có thể chọn thành mapping (so tên sau trim, không phân biệt hoa/thường). Tag không khớp hoặc khớp nhiều concept vẫn được giữ trong `questionbank.question_concepts` làm tag cũ.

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
- `DELETE /questions/{questionId}?expectedVersion=N`: cần `CONTENT_AUTHOR`, tác giả hiện tại và chưa có publication/lịch sử attempt.

Repository luôn lọc đồng thời `question_id` và `workspace_id`. Vì vậy một ID tồn tại ở workspace khác vẫn trả `404`, không làm lộ dữ liệu tenant. Author không xuất hiện trong request và không đổi khi chỉnh sửa.

### Ownership visibility and provenance (TM-141)

- `visibility` separates `PRIVATE`, `ORGANIZATION`, and `PLATFORM` content in search, the editor, and question details. New and migrated questions default to `PRIVATE`. Private questions are readable only by their author; other workspace members receive `404` for detail/audit and cannot find them in search. Editing requires current authorship and `CONTENT_AUTHOR`. TM-173 defines how current authorship can change for organization questions. Organization and platform references are readable only when the caller's current, database-backed workspace permissions include `CONTENT_READ`.
- `LICENSED` is a reserved marketplace-managed classification, not a grant of ownership or visibility. Teacher APIs reject attempts to assign it, exclude it from normal search, and return `404` for direct detail/audit access. A future marketplace flow must verify server-side entitlement before exposing licensed content; UI state or workspace membership is never sufficient.
- `sourceDocument`, `sourceVersion`, `sourceExam`, and `importBatch` hold human-readable source references; `sourcePage` is a positive page number. The existing free-text `source` remains supported. `sourceVersion` identifies the source revision and is distinct from the question's edit version. Missing provenance is shown explicitly as undeclared rather than treated as verified.
- `version` starts at 1 and advances on each successful update. Update requests must send `expectedVersion`; after taking a tenant-scoped row lock the service rejects a stale version with `409 Conflict`. This prevents two tabs from silently overwriting one another. Failed or stale updates neither increment the version nor append audit. The metadata PATCH retains the existing full-form replacement semantics; an omitted visibility keeps its previous value.
- `GET /questions/{questionId}/audit` requires `CONTENT_READ` and the same visibility checks as details. History is newest first and includes actor, action, source fields, source version, page, visibility, question version, and UTC timestamp. Audit writes and question saves share one transaction. Existing questions receive one baseline record at migration; historical edits are not reconstructed. The audit remains metadata-only; TM-48 additionally stores full immutable content and grading revisions.

### Thống kê sử dụng theo phiên bản (TM-51)

`GET /questions/{questionId}/versions/{version}/usage-statistics` yêu cầu `CONTENT_READ` hiệu lực
và áp dụng kiểm tra quyền xem câu hỏi hiện tại và phiên bản lịch sử như API xem phiên bản. Giáo
viên thấy số đếm trong chi tiết câu hỏi và khi mở phiên bản cũ từ lịch sử. API chỉ trả số tổng
hợp trong workspace hiện hành.
Liên kết `/questions?questionId=<id>&questionVersion=<phiên-bản>` mở mục lịch sử tương ứng
khi mục đó có trong lịch sử của câu hỏi.

- `usageCount` đếm bản phát hành đề khác nhau từ các tham chiếu được ghim trong giao dịch phát
  hành. PostgreSQL áp dụng khóa duy nhất theo workspace, ID bản phát hành và câu hỏi. Mỗi tham
  chiếu giữ đúng một phiên bản bất biến. Các tham chiếu cũ có sẵn được tính.
- `exposureCount` đếm bài làm có sự kiện mở phiên bản đó. TM-69 phát `question.opened`, TM-70
  xác thực người gửi và quyền sở hữu bài làm, rồi gọi `QuestionUsageRecorder.recordOpened` với
  workspace của đề và phiên bản từ snapshot. Một sự kiện đến trễ vẫn có thể ghi nhận lần mở
  đầu tiên. Mở lại, gửi lại cùng sự kiện, tải snapshot và xem trước đề không làm tăng số đếm.
- `answeredCount` đếm bài nộp đã chốt có đáp án cho phiên bản đó. TM-66 gọi
  `QuestionUsageRecorder.recordAnswered` trong cùng giao dịch nộp, với thời điểm server ghi nhận
  và tập phiên bản có đáp án trong snapshot nộp bài. TM-66 sở hữu việc kiểm tra và chuyển
  trạng thái `SUBMITTED` trước khi gọi cổng. Lưu hoặc xóa đáp án nháp không cộng lượt.

Hai cổng nội bộ xác minh workspace, bài làm và phiên bản qua snapshot bất biến của Attempt.
Migration `V202612130002` tạo hai bảng có khóa duy nhất theo workspace, bài làm và câu hỏi
trong snapshot. Bảng lượt mở còn có khóa duy nhất theo workspace và event ID. Các bản ghi
trùng giữ nguyên thời điểm đã lưu. Lịch sử hiển thị và trả lời trước khi tích hợp cổng không
được suy ra từ snapshot hoặc đáp án nháp. Cờ USED/UNUSED và lịch sử repetition tiếp tục sử dụng
nguồn dữ liệu riêng. TM-69, TM-70 và TM-66 chịu trách nhiệm nghiệm thu luồng sự kiện và nộp bài thực tế.

## Giao diện

### Bản nháp gói câu hỏi nền tảng (TM-153)

Trong ExamTwin Admin, mục **Gói câu hỏi** yêu cầu `QUESTION_PACK_AUTHOR` trong workspace
`PLATFORM` đang hoạt động. Permission được seed cho `SYSTEM_ADMIN`. Có thể cấp thêm qua override
`GRANT` hoặc role tùy chỉnh trong workspace nền tảng. Quyền hiệu lực và trạng thái membership
được kiểm tra lại mỗi yêu cầu. Người giữ quyền dùng chung các bản nháp của nền tảng.

API `/marketplace/question-packs` tạo bản nháp bằng khóa idempotency. Danh sách và chỉnh sửa nằm
dưới `/authoring/drafts`. Danh sách `/candidates` cung cấp phiên bản hiện hành có nguồn gốc đã khai báo.
Mỗi dòng giữ `questionId` và `version`, nguồn gốc của phiên bản đó, căn cứ, dẫn chứng và
người/thời điểm khai báo do server ghi. Trạng thái `DECLARED` thể hiện khai báo chưa xác minh.
Yêu cầu chỉnh sửa dùng `expectedDraftRevision`. Lỗi một câu hủy toàn bộ lần lưu. Audit ghi
người tạo, người sửa và số lần lưu, cùng các thao tác thêm, bỏ câu hoặc sửa khai báo trong cùng giao dịch.

Ảnh bìa PNG/JPEG dùng media riêng tư với mục đích `QUESTION_PACK_COVER`. Ảnh xem trước yêu cầu
quyền biên soạn đúng workspace. Đổi ảnh giữ dữ liệu ảnh đã tải để bảo toàn tham chiếu lịch sử.

`QuestionPackPublication.freezeReviewedDraft` là application port nội bộ để TM-154 gọi trong
cùng giao dịch duyệt và phát hành. Port khóa đúng lần lưu mà reviewer đã xem, kiểm lại điều kiện
câu hỏi và ghi `packVersion` cùng bản chụp nguồn gốc, khai báo và metadata. PostgreSQL bảo vệ
snapshot và audit theo cơ chế chỉ ghi thêm. TM-154 chịu trách nhiệm xác minh khai báo, định giá,
công bố catalog và phát sự kiện marketplace.

### Duyệt, định giá và phát hành gói câu hỏi (TM-154)

Tác giả có quyền `QUESTION_PACK_AUTHOR` gửi bản đã lưu từ `DRAFT` sang `REVIEW`. Số
`draftRevision` giữ nguyên khi gửi hoặc trả về. Trong lúc chờ duyệt, tác giả có thể đọc bản nháp.
Yêu cầu sửa trả `409 PACK_IN_REVIEW`.

`QUESTION_PACK_REVIEW` được cấp mặc định cho `SYSTEM_ADMIN`. Tài khoản có quyền hiệu lực
trong workspace `PLATFORM` có thể truy cập ExamTwin Admin để duyệt. Reviewer có thể trả về
`DRAFT` kèm ghi chú hoặc phát hành nếu khác cả người gửi duyệt và người chỉnh sửa cuối.
Khi phát hành, từng cặp `questionId` và `version` phải có xác nhận và vẫn đủ điều kiện.
Backend lưu người xác minh và thời điểm trong bản chụp bất biến. Bản chụp, listing, phiên bản
giá đầu tiên, audit và sự kiện outbox `question-pack.published` được ghi trong cùng giao dịch.

Các đường dẫn bên dưới tương đối với `/api/v1/marketplace/question-packs`. Gửi bearer token
và `X-Tenant-Id` của workspace nền tảng. Payload và cấu trúc `ApiResponse` có trong
[OpenAPI](../../contracts/openapi/openapi-skeleton.yaml).

| Phương thức và đường dẫn | Dữ liệu cần gửi |
| --- | --- |
| `POST /authoring/drafts/{packId}/review-submissions` | Query `expectedDraftRevision` |
| `GET /reviews`, `GET /reviews/{packId}` | Danh sách dùng `page` từ 0 và `size` mặc định 20 |
| `POST /reviews/{packId}/returns` | Query `expectedDraftRevision` và JSON `{note}` |
| `POST /{packId}/publish` | Header `Idempotency-Key` và JSON gồm `reviewedDraftRevision`, `verifiedItems`, `amount`, `currency`, `licenseTerms` và `changeNote` tùy chọn |
| `GET /listings`, `GET /listings/{packId}` | Danh sách dùng `page`, `size` và bộ lọc `status` tùy chọn |
| `POST /listings/{packId}/price-versions` | Query `expectedPriceVersion` và các trường giá, tiền tệ, điều khoản, ghi chú như khi phát hành |
| `POST /listings/{packId}/unlisting` | JSON `{reason}` bắt buộc |
| `GET /reviews/cover-images/{mediaId}/content` | Dữ liệu PNG/JPEG riêng tư cho reviewer, dùng `Cache-Control: no-store` |

Chi tiết listing trả `listing`, `currentPrice` và `priceHistory` theo thứ tự mới nhất trước.
Giá là số nguyên đồng dương, tiền tệ `VND` và loại điều khoản `STANDARD`. Reviewer nhập
điều khoản sử dụng khi phát hành và mỗi lần đổi giá. Mỗi phiên bản có ID ổn định, người tạo và
thời điểm tạo để module order có thể chụp đúng giá, tiền tệ và điều khoản tại thời điểm đặt.
Gỡ gói chuyển listing sang `UNLISTED` vĩnh viễn và giữ dữ liệu phát hành, giá cũ và audit.
TM-155 dùng dữ liệu đang bán cho catalog giáo viên. TM-156/TM-157 xử lý snapshot order và giấy phép.

Phát hành lần đầu trả `201`. Cùng khóa và cùng nội dung phát lại biên nhận trong 24 giờ.
Cùng khóa với payload hoặc gói khác trả `409 IDEMPOTENCY_KEY_REUSED`. Khóa mới trên listing
đang bán trả `200` và dữ liệu hiện tại. Các mã lỗi nghiệp vụ gồm `PACK_NOT_IN_REVIEW`,
`PACK_DRAFT_REVISION_CONFLICT`, `PACK_PRICE_VERSION_CONFLICT`, `PACK_SELF_REVIEW_FORBIDDEN`
và `PACK_UNLISTED`. Xác minh thiếu hoặc sai phiên bản trả `422 PACK_VALIDATION_ERROR` với
`PACK_RIGHTS_UNVERIFIED` tại `/verifiedItems`.

`QuestionPackListingApiTests` kiểm tra luồng gửi, trả, phát hành, đổi giá và gỡ với PostgreSQL,
bao gồm bảo toàn lịch sử, kiểm soát truy cập, outbox và phát hành đồng thời.

Trên ExamTwin Admin, tác giả mở **Gói câu hỏi** (`/question-packs`), lưu thay đổi rồi chọn
**Gửi duyệt**. Gói chờ duyệt vẫn xem được trong danh sách bản nháp. Reviewer mở **Duyệt gói
câu hỏi** (`/question-pack-reviews`), kiểm tra dẫn chứng từng câu, nhập giá và xác nhận phát
hành, hoặc trả lại kèm ghi chú. Các thẻ **Đang bán** và **Đã gỡ** hiển thị phiên bản giá hiện
tại, lịch sử điều khoản và người thao tác. Khi backend báo xung đột phiên bản, giao diện tải
lại chi tiết để reviewer kiểm tra dữ liệu mới trước khi xác nhận lại.

### Catalog và xem trước gói câu hỏi (TM-155)

Giáo viên mở **Kho gói câu hỏi** trong Teacher Web. API sử dụng vai trò `TEACHER`
đang hoạt động trong workspace của người gọi. Catalog chỉ đọc listing đang bán
trong workspace nền tảng do backend xác định và dùng phiên bản giá hiện hành.

- `GET /marketplace/question-packs` lọc theo `subject`, `grade`, `coverage`,
  `minPrice` và `maxPrice`. `grade` nhận từ 1 đến 12 hoặc `UNCLASSIFIED`.
- `GET /marketplace/question-packs/{packId}` trả metadata và các câu đầu trong
  bản phát hành. Số câu là `min(3, ceil(questionCount / 5), questionCount - 1)`.
  Gói một câu trả `samples: []` và `previewAvailable: false`. Mẫu dùng số thứ tự,
  đề dạng văn bản và lựa chọn trắc nghiệm. Tệp đính kèm chỉ được biểu thị bằng cờ `hasMedia`.
- `GET /marketplace/question-packs/licensed/{packId}/content` kiểm tra giấy phép
  theo tài khoản, workspace và phiên bản gói trước khi đọc câu hỏi. Bộ xác minh
  mặc định của TM-155 trả `403 LICENSE_REQUIRED`. TM-156/TM-157 cung cấp bộ xác
  minh giấy phép thực tế. Cả hai đường đọc chi tiết dùng cùng lỗi 404 cho gói vắng,
  chưa phát hành hoặc đã gỡ.
- Reviewer có thể chọn khối khi phát hành hoặc dùng
  `PUT /marketplace/question-packs/listings/{packId}/grade` với `{gradeLevel}`.
  `null` nghĩa là chưa phân loại. Thay đổi khối ghi giá trị trước và sau vào audit
  trong cùng giao dịch. Gửi lại cùng giá trị giữ nguyên lịch sử.

### Giao diện ngân hàng câu hỏi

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

READY/REVIEW yêu cầu môn khác “Chưa phân loại” (không phân biệt hoa thường) và ít nhất một `conceptMapping`; tag cũ không còn đủ (D4, TM-45). Câu READY cũ chỉ có tag vẫn giữ trạng thái, nhưng lần lưu tiếp theo phải gửi `conceptIds` với ít nhất một mapping thật. Thiếu metadata trả 422 `QUESTION_METADATA_INCOMPLETE`, liệt kê JSON pointers `/subject`, `/concepts`. Đáp án vẫn được kiểm tra khi lưu. Không thêm cognitiveLevel/source vào cổng metadata đã được PO chốt.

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

## Bàn giao câu hỏi (TM-173)

Trong teacher web, owner hoặc manager mở **Ngân hàng câu hỏi** và bật **Câu hỏi cần bàn giao**. Danh sách và tổng số chỉ tính câu `ORGANIZATION` có tác giả không còn dòng membership `ACTIVE` trong tổ chức. Chi tiết câu đủ điều kiện hiển thị thao tác bàn giao, và hiển thị lưu trữ thay tác giả nếu câu đang `APPROVED` và người thao tác có `CONTENT_REVIEW`.

API sử dụng `GET /questions?handoverOnly=true`, `GET /questions/{questionId}/handover-targets`, `POST /questions/{questionId}/ownership-transfers` và `POST /questions/{questionId}/handover-archives`. Hai thao tác ghi yêu cầu `expectedVersion` và `reason` (1–500 ký tự sau khi bỏ khoảng trắng hai đầu). Bàn giao nhận thêm `newAuthorAccountId`. API kiểm tra lại quyền hiện hành, giới hạn tổ chức và yêu cầu workspace có kiểu `ORGANIZATION`. Câu `PRIVATE`, `PLATFORM`, `LICENSED` và câu ngoài tenant đều được che trong luồng này.

Thao tác ghi khóa câu hỏi theo workspace, sau đó khóa thay đổi membership dùng chung với TM-34 và nhận lời mời. Dữ liệu được đọc lại sau khi có khóa. Nếu tác giả còn bất kỳ membership `ACTIVE` nào, API trả `409 QUESTION_AUTHOR_STILL_ACTIVE`. Gửi lại phiên bản đã được xử lý trả `409 QUESTION_VERSION_CONFLICT`. Nếu dùng thao tác chuyển trạng thái thường để lưu trữ câu `ORGANIZATION` `APPROVED` của tác giả đã rời, API trả `409 QUESTION_HANDOVER_REQUIRED` để yêu cầu lưu trữ có lý do.

Bàn giao đổi `authorId`, tăng `version`, thêm revision và audit `OWNERSHIP_TRANSFERRED` trong cùng giao dịch. Người nhận có thể sửa theo vòng đời hiện hành, ví dụ với `DRAFT`. Lưu trữ dùng quy tắc TM-49, thêm lý do và `authorMembershipState=NO_ACTIVE_MEMBERSHIP` vào audit `TRANSITIONED`. Migration `V202612090900__record_question_handover_audit.sql` thêm trường audit và chặn cập nhật hoặc xóa trực tiếp bản ghi bàn giao. Xóa hợp lệ cả câu chưa từng phát hành vẫn tuân theo quy tắc cascade và tombstone TM-48. Các revision hiện có và tham chiếu đã ghim vào đề tiếp tục được đọc theo TM-48.

## Nhập DOCX và giáo viên duyệt (TM-142)

Các quyết định D1–D16 được chốt ngày 08/11/2026. Không có AI hoặc PDFBox trong pipeline này. `extractorVersion` là `docx-parser-v1`; AI gợi ý taxonomy thuộc TM-161, PDF/OCR thuộc TM-186 và dọn media thuộc TM-187.

| Quyết định | Chủ đề | Quy tắc |
| --- | --- | --- |
| D1 | Định dạng | Chỉ nhận DOCX. PDF bị từ chối với UNSUPPORTED_FORMAT và thông báo "Hiện chỉ hỗ trợ Word (.docx). Hãy mở PDF bằng Word và lưu lại dạng .docx." Gỡ PDFBox. |
| D2 | AI | Gỡ khỏi TM-142. Xóa AI endpoint/token, AiRequest/AiResponse, LimitedBodySubscriber, các biến env và phần docs liên quan. extractorVersion = "docx-parser-v1". Gợi ý taxonomy bằng AI để sang TM-161. |
| D3 | Ảnh | Lưu tạm ở question-imports/{workspaceId}/{importId}/media/{sha256}.{png,jpg}. Khi giáo viên xác minh câu thì ảnh được promote thành question-image và URL tạm trong nội dung được thay bằng URL thật. Chỉ nhận PNG/JPEG, tối đa 5 MB/ảnh và 50 ảnh/file. EMF/WMF/ảnh khác thì chèn [Hình không hỗ trợ] và đánh dấu mediaFormula unresolved. |
| D4 | Công thức | Chuyển OMML sang LaTeX inline đúng vị trí ($...$, công thức đứng riêng một đoạn thì dùng $$...$$). Gặp phần tử OMML chưa hỗ trợ thì chèn text tuyến tính và đánh dấu mediaFormula unresolved. |
| D5 | Loại câu | Có tiêu đề PHẦN thì: Phần I → MULTIPLE_CHOICE, Phần II → TRUE_FALSE (ý a–d map sang A–D), Phần III → SHORT_ANSWER (maxLength 4). Không có tiêu đề PHẦN thì suy theo cấu trúc: 4 phương án A–D → MC; 4 ý a)–d) → TF; đáp án là số → SA; không khớp cái nào thì type để null và unresolved. |
| D6 | Đáp án (hybrid) | Văn bản (Đáp án: B, Chọn B, bảng đáp án cuối file) → confidence 0.95. Định dạng (gạch chân, in đậm, màu khác đen hoặc highlight trên nhãn/phương án) → 0.6, luôn unresolved. Định dạng chỉ được tính khi đúng 1 phương án khác biệt so với 3 phương án còn lại, và không áp dụng cho TRUE_FALSE. Văn bản và định dạng mâu thuẫn nhau → giữ đáp án văn bản, confidence 0.5, unresolved. Không có đáp án → unresolved, không suy đoán. |
| D7 | Taxonomy | Không có AI nên parser chỉ lấy môn từ header ("MÔN THI: Toán" kèm "Tốt nghiệp THPT" → toan-12; tra theo taxonomy/gdpt-2018), confidence 0.9. Không khớp thì để null. Mức nhận thức và concept luôn unresolved; giáo viên gán hàng loạt (D10). |
| D8 | Phần dẫn chung | Đoạn kiểu "Dựa vào thông tin sau trả lời câu X–Y" được chép vào đầu nội dung từng câu X–Y, và content của các câu đó bị đánh dấu unresolved. |
| D9 | Số trang | pageCount ước lượng từ docProps/app.xml Pages và các page break quan sát được. Không có page break thì pageStart/pageEnd của câu là null; không có cả Pages lẫn break thì pageCount cũng null. Luôn kèm pageEstimated: true. |
| D10 | Review hàng loạt | (a) Gán taxonomy hàng loạt: gán môn, mức nhận thức và concept cho các câu được chọn; thao tác này của giáo viên coi như đã xác minh taxonomy. (b) Xác minh hàng loạt: chỉ nhận câu không còn trường unresolved, duplicateOf == null và đang PENDING. Kết quả trả về riêng cho từng câu (partial success), tối đa 100 câu/request. |
| D11 | Trạng thái câu | PENDING, VERIFIED, DISCARDED. Thêm endpoint loại bỏ câu. Một import chuyển COMPLETED khi không còn câu nào PENDING. |
| D12 | Trạng thái job | QUEUED → PROCESSING → REVIEW_REQUIRED → COMPLETED, hoặc FAILED. Không tách được câu nào → FAILED với NO_QUESTIONS_FOUND. |
| D13 | Retry | Tự động: tối đa 3 lần, lease 2 phút. Thủ công: chỉ khi FAILED, tối đa 3 lần/import. Lỗi do chính file (FILE_INVALID, ARCHIVE_UNSAFE, NO_QUESTIONS_FOUND, TOO_MANY_QUESTIONS, TEXT_TOO_LONG) thì không retry tự động. TIMEOUT và INTERNAL thì có. |
| D14 | Upload nhiều file | Tối đa 20 file/lần. Mỗi file là một import riêng với Idempotency-Key riêng. Tối đa 5 job đang chạy (QUEUED + PROCESSING) cho mỗi giáo viên; vượt mức thì file đó bị trả 429 IMPORT_QUOTA_EXCEEDED nhưng các file khác vẫn được nhận. |
| D15 | Giới hạn file | Giữ như hiện tại: 10 MB, 1.000 ZIP entries, 20 MB sau giải nén, 100k ký tự, 100 câu. |
| D16 | Dọn dẹp | Ảnh tạm và bản gốc được giữ tới khi import COMPLETED cộng 30 ngày. Job dọn dẹp tách thành follow-up ticket, không làm trong TM-142. |

### Parser và nguồn bằng chứng

`DocxBlockReader` đọc body theo thứ tự XML, gồm paragraph, run với định dạng, bảng và OMML. Bảng thành Markdown, ô gộp được lặp lại. `OmmlToLatex` giữ công thức tại chỗ: `$...$` inline, `$$...$$` cho paragraph chỉ có công thức. Cấu trúc chưa hiểu giữ text tuyến tính và bắt buộc giáo viên kiểm tra. `ThptQuestionSegmenter` nhận diện tiêu đề PHẦN ngay cả khi ở sau nhãn Câu 1 trong các đề mẫu. `sourceRef` gồm phần, số gốc và thứ tự trong tài liệu; chỉ số API luôn bắt đầu từ 0 theo thứ tự xuất hiện.

Header trong ba block đầu được đối chiếu với chương trình `taxonomy/gdpt-2018` hiện có (Toán 12 và Sinh học 12). Subject có thể được nhận diện, nhưng taxonomy vẫn unresolved cho đến khi giáo viên gán đủ môn, mức nhận thức và concepts. Không suy đoán đáp án thiếu. Lời giải được giữ riêng như bằng chứng, không trộn vào câu hỏi hoặc cấu hình đáp án MC/TF.

Ảnh tạm có object key `question-imports/{workspaceId}/{importId}/media/{sha256}.{png,jpg}`. Nội dung lưu `import-media://{sha256}`; view đổi sang `/api/v1/question-imports/{importId}/media/{sha256}`. Frontend tải bằng token/tenant header và object URL, không dùng URL public. Xác minh promote ảnh thành media `QUESTION_CONTENT`, thay link ở content/phương án/lời giải bằng `/api/v1/media/question-images/{id}/content`. ID media ổn định theo import + hash giúp retry không tạo lại media. Bản gốc và ảnh tạm được giữ cho TM-187; không tự xóa ở đây.

### Job và retry

Upload kiểm tra định dạng, dung lượng và ZIP bounds, khóa owner để kiểm tra quota và Idempotency-Key, lưu source, insert QUEUED và event `question-import.requested` vào outbox trong cùng transaction. Cùng key và cùng source trả cùng import; đổi source trả 409. Mỗi tệp có key riêng. PDF trả 415 `UNSUPPORTED_FORMAT` với hướng dẫn đổi sang Word; vượt quota trả 429 `IMPORT_QUOTA_EXCEEDED`.

Worker dùng CAS chỉ chiếm QUEUED, tăng attempts và lease hai phút; chỉ worker còn lease và đúng attempt mới được ghi kết quả. `checkpoint` ghi stage/blockIndex và manifest media. Lỗi dữ liệu không retry tự động; INTERNAL/TIMEOUT tối đa ba attempts cho mỗi lượt chạy. Retry thủ công chỉ FAILED, tối đa ba lần và bắt đầu lại lượt attempts; kết quả VERIFIED được giữ theo sourceRef + nội dung chuẩn hóa. Không throw lỗi nghiệp vụ vào Kafka.

`QuestionImportSweeper` thu hồi lease mỗi 30 giây, requeue PROCESSING hết lease hoặc FAILED/TIMEOUT khi hết lượt; polling job local chạy riêng mỗi 2 giây. `QUESTION_IMPORT_DISPATCH=local` dùng executor cục bộ; `kafka` chỉ xử lý message từ Kafka. Khi bỏ trống, mặc định local nếu `KAFKA_PUBLISHER_ENABLED=false`, kafka khi bật publisher. `QUESTION_IMPORT_MAX_CONCURRENT` mặc định 2. Cả hai đường dùng cùng CAS và fencing, chịu được message giao lại. Migration TM-142 chưa merge dùng một migration `V202611080000__create_question_import_reviews.sql`, tránh trùng ownership migration trên develop.

### API và review

Tất cả endpoint cần membership hiện hành, CONTENT_AUTHOR, đúng tenant và đúng owner. Upload và xác minh từng câu giữ Idempotency-Key theo contract hiện tại. Retry, discard, taxonomy và verifications không yêu cầu và không sử dụng header này: chúng áp dụng trạng thái dưới khóa, không replay theo key. Retry chỉ nhận FAILED (gửi lại khi job đã rời FAILED trả 409); taxonomy áp dụng payload hiện tại; bulk trả ALREADY_VERIFIED cho câu đã lưu. Các thao tác chỉ tạo câu PRIVATE/DRAFT thông qua chính sách metadata hiện có.

| Method | Path (sau `/api/v1`) | Kết quả |
| --- | --- | --- |
| POST | `/question-imports` | Multipart DOCX, 202 và view QUEUED |
| GET | `/question-imports?status=&page=` | Danh sách owner, 20 import mỗi trang |
| GET | `/question-imports/{id}` | Job, lỗi, trang ước lượng, checkpoint, candidates |
| GET | `/question-imports/{id}/source` | Bản gốc DOCX, no-store |
| GET | `/question-imports/{id}/media/{sha256}` | PNG/JPEG tạm, no-store |
| POST | `/question-imports/{id}/retry` | Retry FAILED, tối đa ba lần thủ công |
| POST | `/question-imports/{id}/candidates/{i}/verification` | Sửa và xác minh đủ sáu nhóm trường, promote ảnh |
| POST | `/question-imports/{id}/candidates/{i}/discard` | Loại PENDING; không xóa câu đã VERIFIED |
| POST | `/question-imports/{id}/taxonomy` | `{candidateIndexes, subject, cognitiveLevel, concepts}` |
| POST | `/question-imports/{id}/verifications` | `{candidateIndexes}`, tối đa 100; kết quả riêng từng câu |

Bulk verification dùng transaction riêng từng câu. Chỉ PENDING, không unresolved, không duplicateOf mới được lưu. Kết quả: VERIFIED, SKIPPED_UNRESOLVED, SKIPPED_DUPLICATE, ALREADY_VERIFIED; DISCARDED trả SKIPPED_DISCARDED và lỗi ghi riêng trả FAILED. Chính sách đáp án và kiểm tra trùng hiện tại vẫn áp dụng ngay lúc lưu. Không có PENDING thì import COMPLETED.

Teacher web hỗ trợ tối đa 20 file, hiển thị kết quả riêng cho từng upload; poll job đang chờ/chạy mỗi ba giây. Review có lọc unresolved/sẵn sàng/đã xác minh/đã loại, badge phần và trang ước lượng, gán taxonomy cho các câu được chọn, xác minh nhóm sẵn sàng và hiển thị kết quả riêng từng câu.

### Kiểm thử

Unit tests sinh DOCX bằng POI, phủ OMML, ba phần, phương án cùng dòng, nhãn trùng, đáp án bảng, định dạng mâu thuẫn, dẫn chung, ảnh không hỗ trợ và page breaks. Integration PostgreSQL kiểm tra state/lease, replay, quota, isolation, partial success, ảnh và local dispatch. Golden tests chỉ chạy khi đặt `TM_IMPORT_GOLDEN_DIR`; file đề thật không được đưa vào commit.

```bash
cd apps/core-service
TM_IMPORT_GOLDEN_DIR=/path/to/local/exams ./mvnw test
# Từ root:
pnpm test:web
pnpm lint:web
pnpm typecheck:web
pnpm validate:contracts
```

Kiểm tra local ngày 08/11/2026: bộ backend đầy đủ qua **733 tests**, không failure/error/skip (`/tmp/tm142-all-backend.log`). Sau các chỉnh sửa cuối, nhóm TM-142 qua **67 ca** (`/tmp/tm142-final-targeted.log`); lần xác nhận parser cuối qua **32 ca**, gồm 24 OMML và 8 parser/golden (`/tmp/tm142-confirmed-parser-final.log`). Golden của hai đề đạt đủ số câu/loại/ảnh/môn, 155/155 công thức Toán supported và công thức log trong đề thật xuất đúng LaTeX mong đợi. Group character chưa hỗ trợ layout được giữ tuyến tính và yêu cầu review.

Toàn bộ frontend qua **405 tests / 56 files** (`/tmp/tm142-all-web-final.log`). Lint, typecheck và production build của cả năm web app đều qua. Spotless, Prettier và `git diff --check` qua. Contracts qua **110 REST examples**, **5 event contracts**, **39 payload schemas**; compatibility so với develop `3d6717b` qua. Đây là bằng chứng local; các file đề thật không được thêm vào source control.


Sửa sau review ngày 08/11/2026: đáp án chỉ nhận dòng `Đáp án:` hoặc dòng `Chọn A–D` độc lập; chữ “chọn” trong nội dung/phương án được giữ nguyên. Golden tests kiểm tra nội dung Sinh câu 13/23 và Toán câu 14. Tổng số trang ưu tiên `docProps/app.xml` (không nhỏ hơn số quan sát từ page breaks); không có page breaks thì `pageStart`/`pageEnd` là null, UI ghi “Chưa xác định vị trí trang”. Công thức trong ô bảng luôn inline `$...$`.

Kiểm tra trùng bỏ qua DISCARDED và bản sao `duplicateOf=candidate:{index}` của chính câu gốc. Trùng phát hiện khi lưu bulk trả SKIPPED_DUPLICATE. Quota dùng `pg_advisory_xact_lock(hashtextextended(ownerId,142))`, không khóa row `identity.accounts`. `TOO_MANY_IMAGES` là lỗi file không tự retry. Migration tạo bảng chưa phát hành đã gộp thành một, status bắt buộc do ứng dụng đặt và không có DEFAULT REVIEW_REQUIRED.

Polling local mặc định 2000 ms (`QUESTION_IMPORT_POLL_DELAY_MS`) và thu hồi lease 30000 ms (`QUESTION_IMPORT_SWEEP_DELAY_MS`) độc lập. Các số liệu kiểm thử ở trên thuộc lần triển khai trước review; kết quả sau các sửa này được ghi riêng sau khi chạy lại.

Kiểm tra sau 9 điểm review: **247 backend regression tests** (toàn bộ nhóm câu hỏi, OMML và migration) qua, không failure/error/skip; golden kiểm tra nội dung Sinh 13/23, Toán 14, tổng 2 trang và pageStart/pageEnd null trên cả hai đề. Integration xác nhận original của cặp trùng được lưu một lần, trùng thực trả SKIPPED_DUPLICATE, bốn endpoint không cần header, advisory lock không khóa identity.accounts và local polling hoạt động qua nhiều lượt. Log: `/tmp/tm142-review-verified-final.log`.

Toàn bộ frontend qua **407 tests / 56 files**. Teacher-web lint, typecheck, build, Prettier/Spotless và diff check qua; 135 operation conventions, 110 REST examples, 5 event contracts và 39 payload schemas hợp lệ. Compatibility với baseline develop qua. Log frontend: `/tmp/tm142-review-web.log`; contracts: `/tmp/tm142-review-contracts.log`. Các import đã lưu kết quả trước khi sửa không tự được parse lại; cần upload lại để nhận dữ liệu parser mới.

## Duyệt gợi ý concept (TM-161)

Giáo viên sở hữu bản nhập DOCX có thể mở hàng đợi khi bản nhập ở trạng thái `REVIEW_REQUIRED` hoặc `COMPLETED`. API yêu cầu membership đang hoạt động và quyền `CONTENT_AUTHOR` trong workspace. Đọc cây chương trình, tra nhãn và kiểm tra concept còn chọn được đều dùng cổng public của curriculum và yêu cầu thêm `CONTENT_READ`.

`lexical-concept-v1` là bộ gợi ý tự động chạy cục bộ qua cổng `ConceptSuggester`. Nó bỏ LaTeX và cú pháp ảnh Markdown, chuẩn hóa tiếng Việt rồi tính điểm theo tỷ lệ từ khớp trong tên concept (70%) và tên bài (30%). Nó trả tối đa ba concept đạt điểm từ 0,2. Điểm thể hiện mức khớp từ vựng. Câu chủ yếu gồm công thức hoặc dùng từ đồng nghĩa có thể cho ít gợi ý. Nhãn UI nên dùng **Gợi ý tự động** cùng `modelVersion`.

- `teachmate.question.import.concept-suggestion.high-confidence-threshold` mặc định là `0.9`. API trả ngưỡng hiện hành và cờ `highConfidence` tính từ điểm đã lưu, kể cả khi đọc lại một gợi ý cũ.
- `teachmate.question.import.concept-suggestion.max-per-candidate` mặc định là `3`, chấp nhận từ 1 đến 12. Bộ gợi ý hiện tại có giới hạn riêng là ba kết quả.

Các endpoint dùng prefix API cấu hình và đường dẫn gốc `/question-imports/{importId}`. Payload thành công nằm trong `data` của envelope chung.

| Phương thức | Đường dẫn tương đối | Request và kết quả |
| --- | --- | --- |
| GET | `/concept-suggestions` | Đọc hàng đợi gồm `modelVersion`, `highConfidenceThreshold` và `items` cho từng câu. |
| POST | `/concept-suggestions/generate` | Gửi `{subjectId, source}`, với `source` là `WORKSPACE` hoặc `PLATFORM`. Trả hàng đợi mới. |
| POST | `/concept-suggestions/confirmations` | Gửi `{suggestionIds}` gồm 1–100 UUID khác nhau. Trả `{results, queue}`. |
| PUT | `/candidates/{candidateIndex}/concept-mapping` | Gửi `{conceptIds, primaryConceptId?}` gồm 1–12 concept hiện còn chọn được. Trả hàng đợi mới. |

Mỗi `items[]` có `candidateIndex` bắt đầu từ 0, `candidateStatus`, `locked`, `confirmed` và `open`. Mỗi hàng chứa ID gợi ý, ID concept, nhãn chương trình, điểm, nguồn, phiên bản và thông tin duyệt. Khi concept đã bị xóa, `label` là `null`; UI có thể hiển thị “Khái niệm không còn tồn tại”. Sau khi xác nhận hoặc sửa, tải lại bản nhập để nhận `conceptIds`, `primaryConceptId` và trạng thái `unresolved` mới nhất.

Trong **Ngân hàng câu hỏi → Nhập từ Word**, hàng đợi **Gợi ý khái niệm tự động** nằm trên danh sách câu hỏi. Giáo viên chọn nguồn và môn trước khi tạo gợi ý. Khi tạo lại, hộp xác nhận báo các gợi ý đang mở sẽ được thay thế. Nhóm đủ điểm có ô chọn và thanh xác nhận tối đa 100 gợi ý mỗi lượt. Nhóm cần duyệt từng câu mở bộ chọn concept, gồm cả lựa chọn concept chính. Hàng đã xác nhận hiển thị nguồn và thời gian theo múi giờ Việt Nam. Form xác minh hiển thị các concept đã khóa và sử dụng các ID đã lưu trong bản nhập.

Kết quả xác nhận hàng loạt giữ thứ tự UUID trong request.

| Kết quả | Điều kiện |
| --- | --- |
| `CONFIRMED` | Gợi ý AI còn mở, đủ điểm, concept còn chọn được và câu đang chờ duyệt, chưa khóa. |
| `SKIPPED_LOW_CONFIDENCE` | Gợi ý còn mở dưới ngưỡng, giáo viên cần duyệt từng câu. |
| `SKIPPED_LOCKED` | Câu đang chờ duyệt đã có mapping xác nhận trước yêu cầu này. |
| `SKIPPED_NOT_PENDING` | Câu hết chờ duyệt hoặc gợi ý hết mở. |
| `SKIPPED_UNAVAILABLE` | Concept đạt điều kiện điểm nhưng không còn chọn được. |
| `NOT_FOUND` | Gợi ý không thuộc bản nhập đang truy cập hoặc không tồn tại. `candidateIndex` là `null`. |

Tạo gợi ý chỉ ghi `SUGGESTED` cho câu `PENDING` chưa khóa và chuyển gợi ý mở trước đó sang `SUPERSEDED`. Xác nhận hàng loạt khóa câu, chọn concept đủ điều kiện có điểm cao nhất làm concept chính và thay thế các gợi ý còn mở của câu đó. Giáo viên có thể mở lại quyết định bằng PUT cho từng câu `PENDING`. Concept chọn từ gợi ý đang mở giữ nguồn `AI`, điểm và phiên bản. Concept chọn thủ công có nguồn `TEACHER` với điểm và phiên bản là `null`. Gợi ý mở không được chọn chuyển sang `REJECTED` kèm người duyệt. Mapping bị thay thế chuyển sang `SUPERSEDED` và giữ thông tin nguồn tạo gợi ý. Các thao tác ghi cùng khóa hàng bản nhập với xác minh, loại và gán taxonomy. Các endpoint này dùng trạng thái hiện hành của bản nhập, với request không cần `Idempotency-Key`.

Xác minh từng câu và hàng loạt tạo `questionbank.question_concept_mappings` từ các ID đã xác nhận, sau khi curriculum kiểm tra lại khả năng chọn. Nếu câu chưa có ID xác nhận, xác minh tiếp tục dùng các tag cũ. Xác nhận concept giải quyết trường `taxonomy` khi câu đã có môn và mức nhận thức. Cây chương trình dùng để gợi ý concept, còn môn và mức nhận thức do luồng nhập và giáo viên xác minh.

Để truy vết, dùng `questionbank.questions.import_batch` tìm `question_imports.id`, đối chiếu `savedQuestionId` trong mảng `candidates`, rồi đọc hàng `question_import_concept_suggestions` theo workspace, import và `candidate_index`. Hàng xác nhận lưu `reviewed_by`, `reviewed_at`, `review_mode` cùng `origin`, `confidence` và `model_version`. Xóa workspace hoặc bản nhập sẽ xóa các hàng gợi ý theo FK. ID concept trong hàng đợi giữ được sau khi xóa concept.

## Import có xem lại (TM-53)

TM-53 hoàn thiện UI giáo viên trên API của TM-142: nút **Nhập từ Word** mở hộp thoại riêng, không đẩy danh sách ngân hàng xuống mặc định. Upload hỗ trợ kéo thả nhiều DOCX, kết quả riêng từng tệp, hướng dẫn định dạng và tệp mẫu hai trang. Bản nhập có trạng thái, số câu, thời gian Asia/Ho_Chi_Minh, checkpoint đang xử lý và tiến độ đã duyệt.

| AC | Triển khai / bằng chứng tự động |
| --- | --- |
| AC1 | `QuestionBank`, `QuestionImportReview`, `public/question-import-template.docx`; tests điểm vào, upload nhiều tệp, giới hạn 20 tệp và kéo thả |
| AC2 | Badge trạng thái, thời gian, progress và retry; tests lỗi file, retry và checkpoint READING |
| AC3 | Nhóm/sắp xếp trang ước lượng và phần, lọc trang giữ index API; `QuestionModal` dùng chung, nguồn trích xuất cạnh editor, điều hướng trước/sau; tests modal, điều hướng và lọc kết hợp |
| AC4 | Badge confidence UI 80%/50%, trường cần xử lý lên đầu, xác nhận chủ động từng trường hoặc tất cả, lý do chặn lưu, lựa chọn giữ trùng chỉ khi có trùng |
| AC5 | Chip đếm, chọn tất cả câu PENDING đang lọc, toolbar sticky chỉ khi có lựa chọn, kết quả riêng từng câu; tests chọn tất cả, gán phân loại và kết quả bulk |
| AC6 | `Button` chung cho action mới, `ConfirmDialog` trước loại câu; test hủy/xác nhận loại |
| AC7 | Backend/API, parser, provenance, bảo vệ upload và ngưỡng unresolved của TM-142 giữ nguyên; tests API và bộ review tiếp tục chạy |

Khác biệt với kế hoạch cũ: mô tả và quyết định con người mới nhất giới hạn TM-53 ở UI. Không thêm `previousImportId`, migration, thay đổi duplicate lookup hoặc cấu hình ngưỡng backend. Form tạo câu hỏi thực tế dùng môn học dạng văn bản tự do, không có danh sách môn từ API; `SubjectInput` dùng chung cho authoring và bulk import để bỏ hardcode Toán/Sinh. Không tạo danh sách môn mới không có nguồn chuẩn.

D09 dùng enum TM-142: QUEUED → PROCESSING → REVIEW_REQUIRED → COMPLETED hoặc FAILED; UPLOADED≈QUEUED, COMMITTED≈COMPLETED chỉ là cách gọi trong đề xuất cũ. Confidence màu là bằng chứng UI, không thay cutoff backend 0.9. Lưu từng câu vẫn cần giáo viên chủ động xác minh đủ sáu nhóm trường; bulk vẫn do API kiểm tra unresolved/trùng trước khi lưu PRIVATE/DRAFT.

PDF/OCR thuộc TM-186, AI taxonomy thuộc TM-161, dọn media thuộc TM-187. Theo quyết định con người mới nhất, malware scanner thuộc ticket riêng gắn D10: phương án mặc định clamd INSTREAM nội bộ, quét đồng bộ trước lưu nguồn, fail-closed và không giữ file khi độc hại/scanner lỗi. TM-53 giữ nguyên upload TM-142; không tuyên bố đã quét mã độc. Người phụ trách cần tạo/link ticket scanner; lần triển khai này không ghi Jira qua API.

Lỗi đã biết từ kế hoạch cũ: duplicate lookup backend hiện theo workspace có thể trả ID PRIVATE của giáo viên khác. Chưa sửa trong phạm vi UI-only; cần xử lý bảo mật riêng. Link xem câu trùng đi qua endpoint chi tiết có kiểm tra quyền, lỗi/404 không được bỏ qua.

Kiểm tra lại ngày 08/11/2026: `VITEST_MAX_THREADS=2 VITEST_MIN_THREADS=1 VITEST_MAX_FORKS=2 VITEST_MIN_FORKS=1 make check` (JAVA_HOME trỏ JDK 21, DOCKER_HOST trỏ socket OrbStack) qua toàn bộ gate: format, event/OpenAPI validation, lint/typecheck và build năm portal, 418 frontend tests tại thời điểm chạy, Spotless và Maven verify **752 tests, 0 failure, 0 error, 1 skipped**. Test bị skip là golden DOCX cần thư mục đề thật bên ngoài repository. Docker/JVM cần chạy ngoài sandbox; các lỗi môi trường trước đó đã được giải quyết. Lần chạy worker mặc định gặp timeout khi tải máy nặng; dùng giới hạn worker có sẵn, không đổi timeout/assertions.

`pnpm validate:contracts` trước đó qua 135 operation conventions, 110 REST examples, 5 event contracts và 39 payload schemas; không thay đổi API/database/event trong TM-53. Sau chỉnh UI cuối, `QuestionBank.test.tsx --maxWorkers=1 --minWorkers=1` qua 41 ca, gồm form import thật chỉ gửi PRIVATE và yêu cầu giáo viên xác minh. Các test review phủ upload/drop, lọc kết hợp, chọn tất cả, modal trước/sau, hủy/xác nhận loại, trùng và kết quả bulk. Lượt cuối `pnpm vitest run apps/teacher-web/src/features/questions --maxWorkers=1 --minWorkers=1` qua **84 ca / 6 file**; `git diff --check` qua.


Kiểm tra trực quan đã chạy lại bằng Chrome headless ngoài sandbox: ảnh trước/sau ở `.ui-evidence/tm53-{before,after}-*.png`, 360×900 và 1280×900, reduced motion. Fixture `.ui-evidence/capture-tm53.cjs` dùng build thật với dữ liệu tổng hợp; baseline là HEAD `8cf6a0c` build riêng trong `/tmp/tm53-baseline`. Các trạng thái danh sách, review, editor, bulk và PROCESSING/READING đều được kiểm tra không tràn ngang. Đã sửa chip trang mobile thành hàng cuộn ngang và giữ cột nguồn sticky cạnh form desktop sau khi xem ảnh. Form import khóa phạm vi PRIVATE và dùng nhãn tiếng Việt; không thay chính sách backend.

Tệp DOCX mẫu đã được Quick Look render để kiểm tra nội dung/đáp án đọc được; thumbnail không chứng minh phân trang Word. Kiểm tra độc lập bằng `DocxQuestionExtractor` thật xác nhận đúng hai câu trên hai trang ước lượng: MULTIPLE_CHOICE đáp án B và SHORT_ANSWER đáp án 7. Không cần mở Word qua công cụ tương tác để có bằng chứng parser này. Ảnh và script capture là bằng chứng local không commit; người duyệt đính kèm PR.

### Chỉnh sửa sau code review TM-53

- Toggle bản nhập/trang/bộ lọc và xác minh có trạng thái chọn nhìn thấy được; trường đã kiểm tra có dấu ✓ và nền thành công. Dùng class nút chung có hover, nút xác minh chính nổi bật và nhãn đang gán/đang xác minh khi chờ API.
- QuestionModal nhận diện native `dialog[open]` ở lớp trên, không đóng workspace khi Escape hủy xác nhận loại câu. Khi đang upload/xử lý, Escape, backdrop và nút đóng không làm mất kết quả. Đóng workspace xóa `importId` khỏi URL; điều hướng câu giữ focus.
- Deep link `questionId` được giữ khi đồng bộ bộ lọc và câu ngoài trang danh sách không bị kết quả search tải chậm xóa mất. Tests phủ thứ tự detail-trước/list-sau và lỗi 403/404 an toàn.
- Điều hướng dùng danh sách PENDING đang lọc, theo đúng thứ tự trang/phần; lưu thành công chuyển câu kế tiếp còn phù hợp. Câu trùng đã xác minh/đã loại mở chỉ xem; nhãn trùng chỉ rõ số câu trong cùng bản nhập, không giả định câu trong ngân hàng thuộc riêng giáo viên.
- Kết quả upload là hàng có badge thành công/lỗi, progress dùng token, tiêu đề trang/phần chỉ xuất hiện đầu nhóm, lời giải không lặp và lỗi chỉ thông báo ở một vùng phù hợp.

Sau review: 93 tests feature qua; teacher-web lint/typecheck/build và format qua. Các test mới phủ native Escape, giữ workspace khi upload, deep link race/lỗi, pending bulk, thứ tự/focus/tự chuyển câu và xem trùng chỉ đọc. Backend/API/migration không đổi; kết quả full gate 752 backend tests ở trên vẫn là bằng chứng của phần backend giữ nguyên, không phải lần chạy Maven mới sau chỉnh UI.

Hai ticket tiếp nối cần người phụ trách tạo/link trước merge (không tạo qua API vì ràng buộc bàn giao local):

1. **Security: duplicate lookup theo quyền người xem**, liên kết TM-53/TM-141. Lọc workspace và viewer: câu của chính tác giả hoặc ORGANIZATION/PLATFORM được phép đọc; không trả ID PRIVATE của người khác, không để câu PRIVATE đó chặn lưu; LICENSED không tự được đưa vào phạm vi. Regression tests cần own/shared/private-peer/cross-tenant cho cả job và save-time verification.
2. **D10: quét DOCX trước lưu nguồn**, liên kết TM-53 và D10. Phương án đã chốt cho việc tiếp nối: clamd nội bộ qua INSTREAM, đồng bộ trước lưu file gốc, từ chối khi độc hại/scanner lỗi (fail-closed), không giữ file và không phát job; có lỗi tiếng Việt và kiểm thử clean/infected/unavailable/timeout. Không có scanner hoặc thay đổi upload backend trong TM-53.

### Hoàn thiện sticky bulk sau review AC5

Thanh bulk đứng trước danh sách nên dùng `sticky top-16` dưới header modal, thay cho `bottom-0`. Khi có lựa chọn, số câu/nút xác minh/nút bỏ chọn luôn hiện; các input phân loại nằm trong disclosure đóng mặc định. Legend có nền paper để không lẫn nội dung cuộn phía sau. Capture Chrome dùng 40 câu, cuộn tới câu 40 và đo panel nằm dưới header, không cao quá 300 px khi thu gọn, nút xác minh có thể dùng và nằm trong panel/viewport ở cả 360×900 và 1280×900. Ảnh bulk thu gọn và mở rộng lưu riêng.

Các polish cùng vòng: QUEUED/PROCESSING dùng panel trạng thái có spinner tôn trọng reduced motion, không hiện tiến độ 0/0, số trang/câu hay tải nguồn sớm; badge có nền paper opaque trên toggle đã chọn; dropzone phản hồi kéo qua và báo khi đang bận; cả hai nút điều hướng đều khóa khi câu chỉ xem không nằm trong PENDING đang lọc; Xem thêm ẩn khi trang cuối trả ít hơn 20 bản nhập. Nút xác minh trường dùng nhãn nhìn thấy ngắn và aria-label đầy đủ.

Kiểm tra sau vòng này: 97 tests feature qua; teacher-web lint/typecheck/build qua. Các test phân loại đã thao tác mở disclosure như người dùng; bổ sung hồi quy trạng thái xử lý, phân trang cuối, drag/busy-drop và điều hướng câu chỉ xem. Không đổi backend/API/migration hoặc tests backend.

## Thời hạn nguồn import (TM-187)

Job `QuestionImportPurgeScheduler` chạy mỗi ngày lúc 03:00 UTC. PostgreSQL advisory
transaction lock `(187, 1)` chặn chạy trùng giữa các instance; mỗi import giữ row lock
và transaction riêng, kiểm tra lại hạn sau khi khóa để không đua với thao tác giáo viên.
Connection pool cần ít nhất hai connection cho job (một giữ lock toàn cục, một xử lý import).

- `COMPLETED`: 30 ngày từ `completedAt` (không đổi khi cập nhật metadata sau đó).
- `FAILED`: 7 ngày từ `updatedAt`.
- `REVIEW_REQUIRED`: 30 ngày từ `updatedAt`, chuyển `EXPIRED` khi dọn thành công.
- `QUEUED`/`PROCESSING` và import chưa đến hạn không bị xóa.

Cấu hình env: `QUESTION_IMPORT_RETENTION_COMPLETED=P30D`,
`QUESTION_IMPORT_RETENTION_FAILED=P7D`, `QUESTION_IMPORT_RETENTION_REVIEW=P30D`
(Duration ISO 8601 dương); `QUESTION_IMPORT_PURGE_CRON=0 0 3 * * *` (UTC).
Tắt lịch có thể dùng cron `-`. Deployment compose truyền env qua `env_file` sẵn có.

Job liệt kê đệ quy đúng prefix `question-imports/{workspaceId}/{importId}/` để xóa
source.docx và cả ảnh chưa vào manifest do worker lỗi. Cần quyền ListBucket theo prefix
và DeleteObject; không bật object versioning/retention nếu cần xóa vật lý ngay.
Không truy cập prefix `question-image/`, bảng media hay bảng câu hỏi ngân hàng.
Giữ candidates, checkpoint, savedQuestionId và timestamps bằng chứng;
chỉ ghi `sourcePurgedAt` sau khi xóa toàn bộ thành công. Storage lỗi hoặc DB rollback
thì lần sau liệt kê phần còn lại và thử lại, kể cả prefix đã rỗng; lỗi một import
không ngăn xử lý import khác. Counter `question.import.purge.objects.deleted`
đếm delete thành công trên object được liệt kê (không tăng cho object đã vắng ở lần retry),
`question.import.purge.errors` đếm lỗi import/job. Trong Prometheus, dấu chấm đổi thành
underscore và counter có hậu tố `_total`. Không gắn tenant/import ID vào metric.

Migration `V202611260900__question_import_retention.sql` thêm `completed_at`,
`source_purged_at`, trạng thái `EXPIRED` và index. Với import COMPLETED cũ, không có
lịch sử chuyển trạng thái nên backfill `completed_at=updated_at` từ bằng chứng hiện có.
Không thay đổi event schema. OpenAPI/client thêm EXPIRED và sourcePurgedAt optional.
GET source/media sau purge trả 410 `QUESTION_IMPORT_SOURCE_PURGED`, sau kiểm tra
quyền CONTENT_AUTHOR và ownership/tenant như trước; retry FAILED đã purge cũng trả 410.
Teacher web hiện badge hết hạn, thông báo thời hạn và vô hiệu tải nguồn/retry sau purge.

Kiểm tra giao diện thủ công khi có dependency frontend: mở hộp thoại Nhập từ Word,
seed/mock một EXPIRED, một COMPLETED có sourcePurgedAt và một FAILED đã purge.
Chụp ở 360/768/1280/1440 px, kiểm tra badge/thông báo, nút tải disabled và không có
retry; kiểm tra hover/focus nút đóng, không tràn ngang và không chồng control.
Ảnh question-image và câu đã lưu phải tiếp tục xem được từ ngân hàng.
