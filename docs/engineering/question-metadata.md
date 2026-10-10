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
- `PATCH /questions/{questionId}`: cần `CONTENT_AUTHOR`.

Repository luôn lọc đồng thời `question_id` và `workspace_id`. Vì vậy một ID tồn tại ở workspace khác vẫn trả `404`, không làm lộ dữ liệu tenant. Author không xuất hiện trong request và không đổi khi chỉnh sửa.

### Ownership visibility and provenance (TM-141)

- `visibility` separates `PRIVATE`, `ORGANIZATION`, and `PLATFORM` content in search, the editor, and question details. New and migrated questions default to `PRIVATE`. Private questions are readable only by their author; other workspace members receive `404` for detail/audit and cannot find them in search. Only the original author with `CONTENT_AUTHOR` may edit a question. Organization and platform references are readable only when the caller's current, database-backed workspace permissions include `CONTENT_READ`.
- `LICENSED` is a reserved marketplace-managed classification, not a grant of ownership or visibility. Teacher APIs reject attempts to assign it, exclude it from normal search, and return `404` for direct detail/audit access. A future marketplace flow must verify server-side entitlement before exposing licensed content; UI state or workspace membership is never sufficient.
- `sourceDocument`, `sourceVersion`, `sourceExam`, and `importBatch` hold human-readable source references; `sourcePage` is a positive page number. The existing free-text `source` remains supported. `sourceVersion` identifies the source revision and is distinct from the question's edit version. Missing provenance is shown explicitly as undeclared rather than treated as verified.
- `version` starts at 1 and advances on each successful update. Update requests must send `expectedVersion`; after taking a tenant-scoped row lock the service rejects a stale version with `409 Conflict`. This prevents two tabs from silently overwriting one another. Failed or stale updates neither increment the version nor append audit. The metadata PATCH retains the existing full-form replacement semantics; an omitted visibility keeps its previous value.
- `GET /questions/{questionId}/audit` requires `CONTENT_READ` and the same visibility checks as details. History is newest first and includes actor, action, source fields, source version, page, visibility, question version, and UTC timestamp. Audit writes and question saves share one transaction. Existing questions receive one baseline record at migration; historical edits are not reconstructed. This is a metadata audit, not a complete content/answer revision store; full snapshots and restore remain assessment/versioning backlog work.

## Giao diện

Teacher web có route `/questions` với các trạng thái loading, empty, error và permission-aware. Giáo viên có thể lọc danh sách, xem toàn bộ metadata, tạo câu hỏi và chỉnh sửa câu hỏi. Thông báo lỗi backend bằng tiếng Việt được hiển thị qua API client chung.

Nội dung câu hỏi dùng Markdown kết hợp LaTeX và được xem trước bằng KaTeX. Giáo viên không cần nhớ cú pháp: MathLive cung cấp vùng soạn trực quan, bàn phím toán học và mẫu cho phân số, căn, lũy thừa, tích phân, tổng, giới hạn, hệ phương trình và ma trận. Mỗi lần xác nhận chèn một công thức inline hoặc riêng dòng tại con trỏ, vì vậy một câu có thể chứa nhiều công thức xen kẽ chữ và ảnh. HTML thô không được thực thi. Editor cho phép tải ảnh PNG/JPEG tối đa 15 MB; backend kiểm tra MIME type và chữ ký file, kiểm tra quyền `CONTENT_AUTHOR`, sau đó lưu object vào MinIO với purpose `QUESTION_CONTENT`.

## Kiểm thử

- Integration test kiểm tra create/search/detail/update, chuẩn hóa concept, tác giả tự động, validation và IDOR giữa hai workspace.
- Frontend unit test kiểm tra filter query, bearer token, tenant header và payload create/update.
- OpenAPI example liên kết trực tiếp từng operation với controller implementation.
