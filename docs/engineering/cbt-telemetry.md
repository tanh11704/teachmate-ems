# Ghi telemetry hành vi CBT (TM-69)

Student Web cung cấp recorder, bộ gom lô và hook `useAttemptTelemetry` trong
`features/exam-session/telemetry`. `ExamWorkspace` đã nối hook vào player CBT.
Hook mặc định tắt và chỉ thu thập khi lượt làm ở trạng thái `IN_PROGRESS`.

## Ghi sự kiện trong player CBT

`ExamWorkspace` dùng `telemetryEnabled` làm điểm bật duy nhất cho TM-70. Chỉ bật khi
server cung cấp tín hiệu ủy quyền analytics hợp lệ theo TM-185/TM-70. Enrollment và JWT
không cung cấp căn cứ để tự bật hook. Khi cờ tắt, hook bỏ qua mọi lời gọi và hủy bộ đệm
nếu đang giữ dữ liệu.

| Thao tác trong player | Method của hook | Event |
| --- | --- | --- |
| Mở câu đầu tiên hoặc điều hướng Trước/Sau, từ lưới câu, từ danh sách đánh dấu | `openQuestion(questionId)` | `question.opened`, rồi `question.revisited` nếu câu từng được mở. Gọi lại với câu đang hiển thị sẽ bị bỏ qua. |
| Chọn hoặc đổi phương án MULTIPLE_CHOICE/TRUE_FALSE | `answer(questionId, itemKey)` hoặc `answer(questionId, itemKeys, statements)` | `answer.selected` khi có lựa chọn từ trạng thái trống, `answer.changed` khi đổi lựa chọn. Recorder kiểm tra item key theo snapshot và gửi nhiều key dưới dạng mảng đã sắp xếp. Xóa đáp án đặt lại trạng thái trống. |
| Nhập, sửa hoặc xóa câu SHORT_ANSWER/ESSAY | `answer(questionId, value)` | `answer.selected` với `value: null` khi chuyển từ trống sang có nội dung. Sửa hoặc xóa văn bản không phát event. Đáp án chỉ gồm khoảng trắng được tính là trống. |
| Đánh dấu hoặc bỏ đánh dấu | `toggleFlag(questionId, flagged)` sau khi server xác nhận | `question.flagged` với `flagged: true` hoặc `false` khi trạng thái thay đổi. |
| Mở màn xem lại hoặc hộp thoại xác nhận nộp | `leaveQuestion(questionId)` | `question.skipped` nếu lượt xem kết thúc khi câu còn trống. `openQuestion` tự kết thúc lượt xem câu cũ trước khi mở câu mới. |

`question.skipped` tính theo từng lượt xem. Khi câu đã có đáp án, rời câu không phát
event này. Ẩn hoặc đóng trang chỉ kích hoạt gửi lô. `revisitCount` bắt đầu từ 1 ở lần mở lại
đầu tiên, tăng theo từng lần mở lại và đặt lại khi tải lại trang.

Với TRUE_FALSE, player gửi vào recorder mọi key có mặt trong `statements`, kể cả
key có giá trị `false`. Khi học sinh đổi Đúng/Sai trên cùng tập key, `answer.changed`
có thể có `from` và `to` giống nhau. Recorder chỉ dùng giá trị boolean trong bộ nhớ để
nhận biết thay đổi, còn payload chỉ mang item key. Khi mở lại bài đang làm, recorder
khởi tạo đáp án và cờ từ snapshot đã lưu, nên quá trình khôi phục không phát event
chọn đáp án hay đánh dấu. Player hiện chưa có ô nhập ESSAY. Recorder vẫn áp dụng
quy tắc `value: null` cho loại câu này.

Gọi các method telemetry độc lập với lưu và nộp bài. Autosave và submit không được
`await` bất kỳ method telemetry nào hoặc dùng kết quả gửi telemetry để quyết định
lưu đáp án, nộp bài hay tính điểm. Kiểm thử player sử dụng luồng autosave và nộp bài
thật với HTTP giả lập khi request telemetry đang chờ, trả HTTP 500 và khi cờ tắt.

## Thời gian và dữ liệu

- Mỗi event có UUID `eventId`, `schemaVersion: 1`, `eventType`, `attemptId`,
  `questionId`, `occurredAt` theo ISO 8601 UTC và `payload` theo loại event.
  Registry payload có version 11. Các trường bổ sung trong registry là tùy chọn.
- `question.opened.payload.index` lấy nguyên `position` từ snapshot, bắt đầu từ 1.
  `payload.timestamp` là giá trị `occurredAt` của event mở câu.
- `elapsed` là thời gian của lượt xem hiện tại tính bằng mili giây theo
  `performance.now()`. Event mở lại có `elapsed: 0` tại thời điểm mở. Thao tác hợp lệ
  trên câu không hiển thị (ví dụ bỏ đánh dấu từ lưới câu) cũng có `elapsed: 0`.
- `remainingTime` của `answer.changed` là số giây còn lại, tối thiểu 0. Recorder lấy
  hiệu giữa deadline và `serverTime` trong snapshot rồi trừ thời gian đơn điệu đã
  trôi qua kể từ khi khởi tạo recorder. Mốc này chỉ dùng cho phân tích. Server quyết
  định thời hạn nộp theo D01.
- Body chỉ mang dữ liệu cần cho telemetry. Token nằm trong header `Authorization`.
  Body loại trừ `tenantId`, `studentId`, email, nội dung văn bản tự do, độ dài và
  hash của văn bản. Student Web không hiện toast hay ghi nội dung event vào console.

## Gửi lô theo D12

Client gửi `POST /api/v1/telemetry/batch` với body `{ "events": [...] }` và gửi
`X-Tenant-Id` qua header. OpenAPI cho phép từ 1 đến 100 event. Client gửi khi đủ 50
event hoặc sau 5 giây, với tối đa một request đang chạy trên mỗi bộ gom lô.
`visibilitychange` sang hidden, `pagehide` và unmount kích hoạt gửi best effort với
`keepalive` khi không có backoff đang chờ. Lô keepalive giới hạn 60.000 byte UTF-8.
Nếu một event vượt giới hạn byte, client thử gửi riêng event đó bằng request thường.

Bộ đệm chỉ nằm trong bộ nhớ và giữ tối đa 500 event, bỏ event cũ nhất khi vượt ngưỡng.
Lỗi 400/422 bỏ cả lô. Lỗi mạng và các HTTP lỗi khác giữ event chưa xác nhận ở đầu
bộ đệm, gửi lại với cùng `eventId` và backoff lũy thừa từ 5 đến tối đa 60 giây.
Tải lại hoặc thoát trang có thể làm mất event chưa gửi. D12 chấp nhận việc mất dữ
liệu telemetry best effort để giữ luồng làm bài độc lập.

## Bàn giao TM-70

- Kiểm tra workspace, attempt, câu thuộc snapshot, quyền truy cập và eligibility
  analytics hiện hành ở server trước khi nhận lô. TM-185/TM-70 cung cấp tín hiệu
  ủy quyền để client có thể bật hook sau này.
- Server suy ra `tenantId`, `studentId`, `receivedAt`, producer và correlation từ
  context đã xác thực và dữ liệu server. Khử trùng theo `eventId`, trả 202 cho lô
  hợp lệ kể cả khi có event trùng. Endpoint nằm trong allowlist miễn
  `Idempotency-Key`. Telemetry không tham gia tính điểm.
- OpenAPI đã khai báo request body. TM-70 phụ trách handler, validation payload
  theo loại event, kiểm tra server-side và bổ sung REST case vào
  `contracts/examples/openapi-contract-cases.yaml` cùng implementation reference.
