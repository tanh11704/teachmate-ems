# Tiếp nhận telemetry hành vi CBT

`POST /api/v1/telemetry/batch` nhận JSON `{ "events": [...] }` theo OpenAPI
`ingestTelemetryBatch`. Học sinh gửi bearer token và cùng `X-Tenant-Id` dùng để làm
bài CBT. Với lớp tham gia bằng mã, header thường là workspace cá nhân của học sinh,
còn lượt làm thuộc workspace của giáo viên. Server kiểm tra membership đang hoạt
động và quyền `ASSESSMENT_TAKE` ở tenant nhận yêu cầu, rồi xác minh chủ lượt làm,
quyền truy cập lượt giao bài và câu hỏi trong snapshot. Receipt và event outbox dùng
workspace của từng lượt làm đã xác minh. Lô gửi lại giữ nguyên `eventId` theo D12.

| HTTP | Kết quả |
| --- | --- |
| 202 | Lô hợp lệ, kể cả khi toàn bộ event bị từ chối. `data.accepted` tính cả `data.duplicates`. `data.rejected` bằng số mục trong `data.rejections`, mỗi mục có vị trí bắt đầu từ 0, UUID nếu đọc được, mã và thông báo. Correlation ID nằm ở `meta.correlationId`. |
| 400 | JSON sai cú pháp, thuộc tính cấp lô ngoài hợp đồng (`INVALID_REQUEST`) hoặc thiếu/sai định dạng tenant header. |
| 401 | Yêu cầu chưa được xác thực. |
| 403 | Tenant ngoài JWT memberships (`CROSS_TENANT_ACCESS_DENIED`) hoặc thiếu membership hoạt động, vai trò học sinh hay quyền làm bài (`ASSESSMENT_ACCESS_DENIED`). |
| 413 | `TELEMETRY_BATCH_TOO_LARGE` khi body vượt giới hạn byte, kể cả request chunked. |
| 422 | `TELEMETRY_BATCH_INVALID` và lỗi tại `/events` khi thiếu mảng hoặc số event ngoài khoảng. |
| 429 | `RATE_LIMIT_EXCEEDED` kèm `Retry-After` tính bằng giây. |

Một event có thể bị từ chối với các mã sau.

| Mã | Lý do |
| --- | --- |
| `INVALID_EVENT` | Sai cấu trúc, UUID, kiểu version hoặc thời gian. |
| `UNSUPPORTED_EVENT_TYPE`, `UNSUPPORTED_SCHEMA_VERSION` | Loại event ngoài sáu loại CBT đã khai báo hoặc version khác 1. |
| `INVALID_PAYLOAD` | Sai trường/kiểu/giới hạn theo loại event hoặc key lựa chọn không có trong snapshot. Với câu trả lời tự do, client gửi `value: null`. |
| `IDENTIFIER_MISMATCH` | `attemptId` hoặc `questionId` trong payload khác định danh ở cấp event. |
| `ATTEMPT_NOT_FOUND`, `QUESTION_NOT_IN_ATTEMPT` | Học sinh không sở hữu lượt làm, mất quyền truy cập lượt giao bài hoặc câu hỏi không có trong snapshot. |
| `OCCURRED_AT_OUT_OF_RANGE` | Thời gian nằm ngoài cửa sổ hợp lệ. |
| `EVENT_ID_CONFLICT` | UUID đã dùng cho lượt làm, loại event hoặc chủ sở hữu khác, hoặc đã tồn tại trong outbox. |
| `ANALYTICS_NOT_PERMITTED` | Học sinh không đủ điều kiện xử lý cho mục đích phân tích học tập. |

## Giới hạn MVP

| Giới hạn | Mặc định | Cấu hình |
| --- | --- | --- |
| Tần suất theo tài khoản và cửa sổ | 60 request mỗi phút | `API_RATE_LIMIT_TELEMETRY_CAPACITY`, `API_RATE_LIMIT_WINDOW` (mặc định `PT1M`) |
| Kích thước body | 262144 byte (256 KiB) | `TELEMETRY_MAX_BATCH_BYTES` |
| Số event mỗi lô | 1–100 | Cố định theo OpenAPI |
| Sai lệch đồng hồ | `PT5M` | `TELEMETRY_CLOCK_SKEW` |
| `value`, `from`, `to` | Tối đa 64 ký tự mỗi chuỗi, tối đa 20 phần tử mỗi mảng | Cố định theo hợp đồng ingest |

Các giới hạn trên là **giá trị MVP, rà lại sau k6**. Khoảng hợp lệ gồm cả hai biên
`startedAt - skew <= occurredAt <= min(receivedAt, deadline) + skew`.
Bucket `telemetry:account:<sub>` dùng subject đã xác thực nên một tài khoản dùng chung
hạn mức khi đổi workspace. Bucket này độc lập với quota của luồng lưu và nộp bài.

## Consent và xử lý bất đồng bộ

Ingest kiểm tra mục đích `LEARNING_ANALYTICS` cho `studentId` của lượt làm đã xác minh.
Khi enforcement tắt, event hợp lệ được tiếp nhận. Khi enforcement bật và học sinh không đủ
điều kiện, mọi event còn lại bị từ chối với `ANALYTICS_NOT_PERMITTED` trong phản hồi 202.
Các event này không tạo receipt, outbox hay lượt mở câu. `exposureCount` có thể thấp hơn số
lượt mở thực tế khi enforcement bật. `CORE_ASSESSMENT` chỉ cấp quyền xử lý cho mục đích
đánh giá cốt lõi. Pipeline dùng event cho behavioral profiling hoặc nghiên cứu phải kiểm tra
purpose riêng (`OPTIONAL_TELEMETRY` hoặc `RESEARCH`) khi xử lý tiếp.

Giao dịch kiểm tra consent kết thúc trước giao dịch ghi lô để giải phóng khóa consent
dùng chung với CBT. Nếu một lần thu hồi hoàn tất sau bước kiểm tra, lô đang xử lý vẫn
có thể được ghi và phát. Các lô kiểm tra sau khi thu hồi sẽ bị từ chối nếu học sinh
không còn đủ điều kiện. Consumer TM-72 cần kiểm tra lại quyền xử lý hiện hành theo
mục đích trước khi dùng event.

Event đủ điều kiện dùng UUID client để claim trong `telemetry.event_receipts`. Lần gửi lại
trùng workspace, học sinh, lượt làm và loại event được tính là duplicate, kể cả trong cùng một
lô. Mỗi UUID mới có một envelope trong `platform.domain_event_outbox` cùng transaction với
receipt. Server gắn workspace, lượt làm, thời điểm nhận và correlation từ context đã xác thực
và dữ liệu server. Payload chỉ mang trường CBT cho phép. Với `question.opened`, dịch
vụ ghi lượt tiếp xúc cho phiên bản câu hỏi trong snapshot, tối đa một lượt cho mỗi
câu trong một bài.

Kafka relay phát bất đồng bộ theo cơ chế at-least-once và giữ `eventId` cho consumer khử
trùng. Endpoint đọc snapshot mà không lấy khóa ghi trên lượt làm. Lưu, nộp và chấm bài
tiếp tục độc lập với kết quả ingest và Kafka. Việc đặt lịch retention hoặc purge receipt nằm
ngoài TM-70.

## Follow-up

Cần ticket riêng cung cấp tín hiệu analytics authorization cho student-web trước khi bật
`telemetryEnabled`. Tích hợp gửi cùng tenant header với các yêu cầu CBT. Server kiểm
tra consent hiện hành tại ingest.
