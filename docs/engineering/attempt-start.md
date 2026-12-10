# Bắt đầu và đọc lượt làm bài (TM-61)

## API dành cho học sinh

Hai endpoint dùng prefix mặc định `/api/v1`, Bearer token và header `X-Tenant-Id`.
Membership STUDENT hiện hành phải có `ASSESSMENT_TAKE`. Server kiểm tra quyền trong
cơ sở dữ liệu ở controller và use case. Assignment phải có người nhận tường minh
là tài khoản đang gọi, còn ghi danh trong lớp đang hoạt động.

| Yêu cầu | Hành vi |
| --- | --- |
| `POST /api/v1/attempts` với body `{"assignmentId":"<uuid>"}` | 201 khi tạo lượt. 200 với cùng `attemptId` khi chủ lượt làm mở lại lượt đang diễn ra và còn hạn. |
| `GET /api/v1/attempts/{attemptId}` | 200 cho chính chủ lượt làm nếu vẫn là người nhận và còn ghi danh. Đọc lại được sau khi tải lại trang. |

Cả hai trả `data` kiểu `StudentAttempt` với `attemptId`, `assignmentId`, `attemptNumber`,
`maxAttempts`, `status`, `startedAt`, `deadline`, `serverTime`, `durationSeconds`, `title`,
`assessmentType` và `items`. Mỗi item có vị trí, ID, loại và nội dung câu, các phương án theo
thứ tự đã lưu, giới hạn độ dài câu trả lời ngắn nếu có và thời gian dự kiến. Các phương án
gồm `itemKey` và `content`. DTO loại trừ điểm, đáp án, quy tắc chấm, giải thích và các
ID nội bộ của assessment, workspace, publication hoặc phiên bản policy.
Dùng `serverTime` và `deadline` để hiển thị thời gian còn lại. Timestamp trao đổi theo UTC,
portal hiển thị theo `Asia/Ho_Chi_Minh`.

GET chỉ đọc. Khi `serverTime >= deadline`, GET trả `EXPIRED` kể cả nếu trước đó chưa
lưu chuyển trạng thái. Lỗi dùng `application/problem+json` cùng correlation ID.

| HTTP | Mã và tình huống |
| --- | --- |
| 400 | `TENANT_CONTEXT_REQUIRED` khi thiếu header tenant, `INVALID_REQUEST` khi request sai định dạng. |
| 401 | `UNAUTHENTICATED` khi thiếu xác thực. |
| 403 | `ASSESSMENT_ACCESS_DENIED` khi tư cách hoặc quyền làm bài không hợp lệ. |
| 404 | `ASSIGNMENT_NOT_FOUND` khi start không thấy assignment đủ điều kiện. `ATTEMPT_NOT_FOUND` khi GET không thấy lượt đủ điều kiện của chính chủ. |
| 409 | `ATTEMPT_WINDOW_CLOSED` ngoài khung giờ, `ATTEMPT_LIMIT_EXCEEDED` hết lượt hoặc `ATTEMPT_CONFLICT` khi ghi vấp ràng buộc dữ liệu. |
| 422 | `VALIDATION_ERROR` với con trỏ `/assignmentId` khi thiếu ID trong body. |

## Giao dịch start và snapshot

- Theo D01, khung giờ hiệu lực là phần giao giữa khung giờ publication policy và assignment.
  Nếu một đầu mút policy trống, dùng đầu mút tương ứng của assignment. Server gọi
  `AttemptPolicyEnforcement.start(snapshot, attemptsUsed)` với khung giờ nửa mở
  `opensAt <= serverNow < closesAt`. `StartDecision` trả hạn nhỏ hơn giữa
  `startedAt + durationSeconds` và `closesAt`. Thời lượng 0 dùng `closesAt`.
  `startedAt` và `deadline` được cắt xuống microsecond. Trường ngoài `assignmentId`
  trong request bị bỏ qua.
- D02 vẫn mang trạng thái **Đề xuất** trong decision register. TM-61 áp dụng quy tắc
  chặt hơn đã được người phụ trách chốt. Mỗi cặp học sinh và assignment chỉ có tối đa
  một lượt `IN_PROGRESS` cho mọi `maxAttempts`. Retry, hai tab và hai thiết bị cùng
  nhận ID cũ khi còn hạn. Resume giữ nguyên số lượt, các item và outbox.
- Start lấy khóa `FOR SHARE` trên assessment để tuần tự hóa với giao dịch publish
  giữ `FOR UPDATE`. Sau đó lấy advisory lock theo `(workspace, assignment, student)`
  và kiểm tra lại eligibility. Truy vấn ghi danh đối chiếu trực tiếp tài khoản,
  workspace và lớp do assignment xác định. Việc tìm lượt đang làm, chuyển lượt quá hạn sang
  `EXPIRED`, đếm mọi lượt và ghi lượt mới chạy trong cùng giao dịch READ COMMITTED.
  Chuyển `EXPIRED` vẫn được giữ nếu policy từ chối vì hết lượt hoặc hết khung giờ.
  Index partial `attempt_single_in_progress`, unique `attempt_number_unique` và
  CHECK `attempt_number <= max_attempts` bảo vệ ở tầng lưu trữ. Vi phạm ràng buộc
  khi ghi attempt hoặc item trả
  `ATTEMPT_CONFLICT` và giao dịch rollback.
- Workspace lưu trong attempt là workspace của assignment. Mỗi assignment hợp lệ có bộ
  đếm riêng, kể cả assignment bổ sung. Khi phát hành assignment, TM-59 áp dụng ràng buộc
  recipient duy nhất theo học sinh và assessment. Sau kiểm tra eligibility, module attempt tạo tenant context nội bộ cho
  `QuestionSnapshotUseCase.contentForAttempt` từ workspace của attempt, tài khoản xác thực
  và correlation ID. Workspace nội bộ lấy từ dữ liệu server. Verifier kiểm tra ownership
  và publication cho cả lượt đang làm và lượt hết giờ khi đọc lại snapshot. Chủ
  lượt hết giờ vẫn đọc được nội dung câu hỏi khi còn quyền làm bài, là người nhận bài
  và còn ghi danh. TM-62 dùng nội dung này để hiển thị. TM-66 dùng quyền chấm riêng.
- Migration `V202612090001` lưu `(workspaceId, assessmentId, policyVersion)`,
  publication ID, items version, khung giờ hiệu lực, deadline, cờ shuffle và số lượt tối đa.
  Item giữ question ID, phiên bản, điểm và thứ tự phương án. Fisher–Yates với
  `SecureRandom` áp dụng cho toàn bộ thứ tự câu khi bật `shuffleQuestions` và chỉ
  áp dụng cho phương án MULTIPLE_CHOICE khi bật `shuffleAnswers`. Item key giữ nguyên.
  TRUE_FALSE giữ thứ tự gốc. Câu không có phương án lưu mảng rỗng. Trigger bảo vệ
  snapshot và các item. Lượt làm chỉ có thể chuyển từ IN_PROGRESS sang EXPIRED trong
  TM-61. Các phiên bản câu hỏi
  được đọc qua pin của publication, nên việc sửa bản nháp hoặc phát hành lại giữ nguyên
  nội dung, điểm và policy của lượt cũ.
- Khi tạo lượt mới, `attempt.started` v1 được ghi vào outbox trong cùng giao dịch.
  `tenantId` là workspace của assignment và `aggregateId` là attempt ID. Payload
  gồm `attemptId`, `studentId`, `assessmentId`, `startedAt` và metadata liên kết
  `assignmentId`, `publicationId`, `policyVersion`, `attemptNumber`, `deadline`.

## Bàn giao

- Portal học sinh dùng `startable` từ [danh sách bài được giao](student-assignments.md)
  để hiện nút làm bài và `resumable` để chọn nhãn **Tiếp tục làm bài**.
  Lượt đang làm còn hạn giữ trạng thái OPEN kể cả khi đã dùng hết lượt mới.
  Cả hai thao tác gọi POST với cùng `assignmentId`. Sau 200 hoặc 201, portal mở
  `/attempts/:attemptId`. Trang gọi GET với ID trên URL khi tải lại. Trang hiển thị
  hạn nộp, số lượt và thứ tự câu đã lưu. Phần hiển thị nội dung câu và nhập câu trả lời
  thuộc TM-62. Chuyển bài hết lượt từ tab OPEN sang DONE
  ở mức truy vấn cần một ticket follow-up với read model hoặc truy vấn cross-schema
  được duyệt, vì catalog assessment và dữ liệu attempt thuộc hai module.
- TM-62 dùng nội dung, vị trí và `itemKey` từ GET để render câu và ghi nhận câu trả lời.
  TM-64 chịu trách nhiệm lưu câu trả lời theo phiên bản. TM-66 dùng deadline và điểm
  đã lưu để nộp và chấm; TM-66 bổ sung trạng thái SUBMITTED. Các lượt EXPIRED vẫn
  tính vào số lượt đã sử dụng.
- TM-65 đang Done trên Jira và phần reconnect chưa có code trong repo tại thời điểm bàn
  giao. Reconnect sẽ thêm gate `AttemptPolicyEnforcement.reconnect` vào GET hoặc một
  endpoint riêng, giữ DTO hiện có. TM-61 cung cấp GET chỉ đọc và dùng nguyên deadline
  khi đọc lại.
