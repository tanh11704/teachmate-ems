# Cấu hình policy bài đánh giá (TM-57)

Giáo viên mở **Bài đánh giá** (`/assessments`) để tạo đề nháp, chọn đề đã lưu, chỉnh policy, xem trước và lưu phiên bản mới. Đề ở đây chỉ chứa tên và policy; nội dung, phát hành và giao đề thuộc các story tiếp theo. Accommodation riêng học sinh không thuộc TM-57.

## Contract và lưu trữ

- `listAssessments` / `getAssessment`: danh sách đề và cấu hình hiện tại.
- `configureAssessmentPolicy`: `PUT /assessments/{assessmentId}` với `title`, `expectedVersion`, `policy`. Client tự tạo UUID cho đề mới, giữ ID qua lần retry; UI không yêu cầu người dùng nhập ID. `expectedVersion=0` tạo đề, các lần sửa dùng phiên bản hiện tại. Replay ngay với cùng payload trả cùng snapshot. Replay cũ sau một lần sửa khác trả 409; tải lại trước khi sửa tiếp.
- `previewAssessmentPolicy`: validate cấu hình và trả `serverTime`, khả năng bắt đầu ngay (giả định chưa làm lần nào), deadline nếu bắt đầu ngay. Không lưu dữ liệu, không tạo bài làm. Header idempotency được chấp nhận theo REST convention nhưng không cần lưu vì không có side effect.
- `getAssessmentPolicyVersion`: đọc snapshot lịch sử theo đề, workspace và version.

Mọi endpoint dùng `TenantContext`, membership hiện hành của TEACHER / ORG_OWNER / ORG_MANAGER và quyền `ASSESSMENT_READ` hoặc `ASSESSMENT_MANAGE`. Học sinh không đọc cấu hình qua các endpoint quản lý. Tra cứu và khóa dữ liệu luôn chứa workspace. ID thuộc workspace khác được che bằng 404, kể cả PUT tạo mới dùng ID trùng.

Migration `V202610170001` tạo đề và snapshot với foreign key ghép workspace/đề/version, check constraint và trigger cấm update/delete snapshot. Khóa dòng đề tuần tự hóa các lần sửa; `expectedVersion` chặn ghi đè. Không sửa snapshot cũ khi thay đổi đề. Giới hạn kỹ thuật: thời lượng 1–604800 giây, 1–100 lần làm, reconnect 0–604800 giây; số 0 tắt reconnect.

## Phân chia trách nhiệm

- `Assessment` giữ invariant của đề và quy tắc tạo/revise phiên bản, retry và stale write; kết quả `Revision` trả rõ assessment và cờ `changed`, không dựa vào identity của object. `PolicySnapshot` tự kiểm tra dữ liệu snapshot.
- `AssessmentConfigurationService` điều phối transaction cấu hình, thông qua input port `ConfigureAssessmentPolicy`.
- `AssessmentQueryService` chỉ đọc đề/lịch sử qua `AssessmentQueries`; `AssessmentPolicyPreviewService` chỉ tính preview qua `PreviewAssessmentPolicy`, không phụ thuộc persistence.
- `AssessmentAuthorization` tập trung kiểm tra membership và quyền ở application boundary. Kiểm tra HTTP vẫn giữ để bảo vệ endpoint.
- `JpaAssessmentStore` chỉ xử lý tenant-scoped persistence, lock và append snapshot. `create`/`update` và `find`/`findForUpdate` là thao tác riêng, không dùng cờ boolean. Vi phạm constraint được diễn giải trong adapter; presentation không phụ thuộc exception của database.
- `assessmentClock` được inject cho các use case dùng thời gian; cấu hình Clock nằm ở infrastructure.
- `useAssessmentPolicies` quản lý request và trạng thái editor; component `AssessmentPolicies` render form và thông báo.

## Enforcement và ranh giới tích hợp

`AttemptPolicyEnforcement` là application port nội bộ, dùng Clock UTC phía server. Khi module attempt được triển khai, nó phải:

1. Kiểm tra tenant, học sinh được giao đề, membership và quyền làm bài; trong transaction/lock của attempt, đếm số lần đã dùng ở database rồi gọi `start`.
2. Lưu `(workspaceId, assessmentId, policyVersion)` cùng thời điểm bắt đầu và deadline từ `StartDecision`. Tải đúng snapshot đã lưu cho mọi lần submit/reconnect/feedback; không đọc policy hiện tại thay thế.
3. Lấy thời điểm mất kết nối, trạng thái đã nộp từ dữ liệu server; gọi gate trước khi lưu bài, resume hoặc trả đáp án/feedback. Không nhận các facts này từ client. Chỉ cho feedback khi trạng thái nộp đã được server xác nhận.
4. Khi dựng đề, áp dụng các cờ shuffle và lưu thứ tự vào snapshot bài làm; reconnect giữ nguyên thứ tự. Việc xáo trộn và dựng nội dung thuộc luồng làm bài, chưa tồn tại trong repository.

Port này không được expose thành API cho client tự khai số lần làm, phiên bản, deadline hoặc giờ mất kết nối. Hiện chưa có attempt lifecycle trong repository nên AC1 và enforcement xuyên suốt học sinh chưa thể nghiệm thu; TM-61/TM-65/TM-66/TM-67 cần nối port trên. Không tạo API bắt đầu/nộp bài giả trong story cấu hình.

## D01 / D07 cần PO xác nhận trước release

Decision register vẫn giữ trạng thái **Đề xuất**. Implementation hiện dùng semantics đề xuất để review/test; không coi đây là quyết định sản phẩm đã duyệt:

- API/database dùng UTC instants có offset; UI hiển thị và nhập Asia/Ho_Chi_Minh theo RULES.md, giữ độ chính xác đến giây.
- Bắt đầu trong `[opensAt, closesAt)`. Deadline bằng min(bắt đầu + thời lượng, đóng đề). Gate nộp chấp nhận giờ server `<= deadline`; hiện đo lúc gọi application port, chưa có HTTP ingress nhận bài để chốt `receivedAt`. PO + Backend cần chốt cách lấy receivedAt ở luồng submit.
- Reconnect trong grace (kể cả thời điểm bằng hạn) và chưa quá deadline. Không tự gia hạn hoặc thay đổi snapshot; grace 0 chặn reconnect.
- `HIDDEN` không hiện đáp án/feedback; `AFTER_SUBMIT` cần đã nộp; `AFTER_WINDOW` cần đã nộp và giờ server >= đóng đề. Công bố điểm là luồng riêng, không suy ra từ feedback mode.

Kiểm thử: `AssessmentPolicyTests` kiểm tra timing/limit/reconnect/feedback/authorization bằng Clock cố định; `AssessmentPolicyApiTests` chạy HTTP + PostgreSQL thật, kiểm tra version/replay/concurrency/immutability/validation/tenant/role/revocation. Contract examples và Vitest kiểm tra payload, timezone và lỗi field.

Domain dùng enum `AssessmentPolicyError`; presentation ánh xạ HTTP status bằng switch đầy đủ, không mặc định mã lỗi mới thành 409. Mapper của request cấu hình cung cấp đường dẫn `policy.<field>` khi validation policy thất bại; preview giữ field ở gốc. Error handler không suy đoán cấu trúc payload từ HTTP method.
