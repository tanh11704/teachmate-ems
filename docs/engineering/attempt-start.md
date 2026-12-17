# Bắt đầu lượt làm bài và ghi câu trả lời (TM-61, TM-62, TM-64)

## Đồng hồ, đánh dấu và xem lại (TM-63)

- Student Web đọc lại `serverTime` và `deadline` khi tải trang và đếm lùi bằng
  đồng hồ đơn điệu của trình duyệt. Khi trang hiện lại, được khôi phục hoặc có
  kết nối trở lại, ứng dụng đồng bộ lại mốc thời gian mà vẫn giữ bản nháp.
  Khi hết giờ, giao diện khóa ghi và vẫn hiển
  thị nội dung đã tải. Server quyết định hạn ghi theo D01.
- GET lượt làm và POST start/resume trả `review.open` và
  `review.flaggedQuestionIds`. Lượt làm cũ mặc định đóng xem lại và chưa có dấu.
  Navigator và màn hình xem lại phân loại câu từ bản nháp TM-62. Mở màn hình
  xem lại không nộp bài.
- Mở hoặc đóng xem lại có hiệu lực ngay trên giao diện. Khi còn giờ, ứng dụng
  lưu chế độ ở nền theo thứ tự và ưu tiên lựa chọn mới nhất. Lỗi lưu cho phép
  thử lại trong khi học sinh vẫn làm bài. Yêu cầu lưu chế độ và đánh dấu có
  thời hạn chờ 10 giây. Sau khi hết giờ, học sinh vẫn có thể mở hoặc đóng xem
  lại ở chế độ chỉ đọc.
- PUT `/attempts/{attemptId}/reviews/current` và PUT
  `/attempts/{attemptId}/question-flags/{questionId}` nhận `{"enabled":true}`
  hoặc `{"enabled":false}`. Cả hai trả trạng thái đã lưu. Chúng dùng cùng
  kiểm tra quyền, chủ sở hữu và ghi danh với GET. Server khóa lượt làm và kiểm
  tra deadline trước khi cập nhật. Lặp lại cùng giá trị không tạo bản ghi trùng.
- Migration `V202612110100` lưu chế độ xem lại và dấu theo workspace/lượt
  làm. Dấu dùng khóa ngoại tới item trong snapshot.

## API dành cho học sinh

Các endpoint dùng prefix mặc định `/api/v1`, Bearer token và header `X-Tenant-Id`.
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
thứ tự đã lưu, giới hạn độ dài câu trả lời ngắn nếu có, thời gian dự kiến và câu trả lời
đã lưu của học sinh. Các phương án gồm `itemKey` và `content`. DTO loại trừ điểm, đáp án đúng,
quy tắc chấm, giải thích và các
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

## Câu trả lời có phiên bản (TM-62, TM-64)

`PUT /api/v1/attempts/{attemptId}/answers/{questionId}` lưu toàn bộ giá trị cùng
`expectedVersion` trong JSON. `DELETE` cùng đường dẫn nhận `expectedVersion` trong
query string. Hai thao tác dùng cùng kiểm tra chính chủ, quyền và eligibility với GET.
Server giữ khóa dòng lượt làm, kiểm tra `IN_PROGRESS` và deadline, rồi chỉ ghi nếu
phiên bản khớp. Câu chưa từng ghi dùng 0. Server xác định loại câu và phương án
từ snapshot. Khóa ngoại của `attempt.attempt_answers` bảo vệ bộ workspace, attempt
và question.

Hợp đồng OpenAPI 0.68.0 yêu cầu phiên bản trên cả hai thao tác ghi. Khi triển khai,
cập nhật core-service và Student Web cùng đợt. Tab mở từ trước khi cập nhật cần tải
lại để nhận client mới và đọc phiên bản hiện hành trước khi lưu. Câu trả lời đã lưu
và bản ghi đã xóa giữ nguyên phiên bản trong cơ sở dữ liệu.

| Loại trong snapshot | Body PUT và quy tắc |
| --- | --- |
| `MULTIPLE_CHOICE` | `{"selectedKey":"B"}` với key thuộc câu hỏi. |
| `TRUE_FALSE` | `{"statements":{"A":true,"C":false}}` với ít nhất một ý, mọi key thuộc câu hỏi và mọi giá trị là boolean. Gửi toàn bộ các ý đang chọn, kể cả khi chưa chọn đủ. |
| `SHORT_ANSWER` | `{"text":"1,"}`. Server trim rồi kiểm tra từ 1 đến `shortAnswerMaxLength` ký tự và mẫu `^-?[0-9]*(,[0-9]*)?$`. Bản nháp như `-` hoặc `1,` được chấp nhận. |
| `ESSAY` | Chỉ đọc. PUT và DELETE đều từ chối. |

PUT và DELETE trả 200 với `data` gồm `questionId`, `version` và `updatedAt` theo UTC.
PUT còn trả đúng một trường giá trị như bảng trên. Mỗi lần ghi tăng version của câu đó
từ 1. DELETE lưu tombstone với giá trị SQL NULL và vẫn tăng version. GET và POST
khi resume trả giá trị đã lưu trong `items[].answer`, hoặc `null` nếu chưa có giá trị
hay đã xóa. `items[].answerVersion` luôn mang phiên bản hiện hành, gồm cả phiên bản
của câu đã xóa. Các response loại trừ đáp án đúng, điểm và kết quả chấm.

| HTTP | Mã và tình huống |
| --- | --- |
| 400 | `INVALID_REQUEST` khi JSON hoặc ID sai định dạng, hay body có trường không được khai báo. |
| 403 / 404 | `ASSESSMENT_ACCESS_DENIED` hoặc `ATTEMPT_NOT_FOUND` theo quy tắc GET. |
| 404 | `ATTEMPT_ITEM_NOT_FOUND` khi câu không thuộc snapshot của attempt. |
| 409 | `ATTEMPT_NOT_IN_PROGRESS` khi đã tới hạn hoặc lượt làm không còn nhận câu trả lời. Không ghi dữ liệu. |
| 409 | `ANSWER_VERSION_CONFLICT` khi hai phiên bản khác nhau. `currentAnswer` chứa `version`, `answer` và `savedAt`. |
| 422 | `ANSWER_INVALID` với `/expectedVersion` khi thiếu phiên bản hoặc phiên bản không phải số nguyên không âm hợp lệ. |
| 422 | `ANSWER_INVALID` kèm `errors[0].field` là `/selectedKey`, `/statements` hoặc `/text`. Chuỗi rỗng và map rỗng bị từ chối. Dùng DELETE để xóa. |
| 422 | `ANSWER_TYPE_UNSUPPORTED` khi gửi PUT hoặc DELETE cho câu tự luận. |

## Bàn giao

### Thời gian thêm theo học sinh (TM-147)

Giáo viên có membership `TEACHER` đang hoạt động, quyền `ASSESSMENT_MANAGE` và
quyền quản lý lớp có thể gọi `GET` hoặc
`PUT /assessments/{assessmentId}/assignments/{assignmentId}/recipients/{studentId}/accommodation`.
Học sinh phải là người nhận bài và còn ghi danh. `GET` trả 0 giây với metadata
rỗng khi chưa có cấu hình. `PUT` nhận `extraTimeSeconds` và `reason` bắt buộc.
Gửi 0 giây để thu hồi cho lượt mới. Máy chủ ghi người thực hiện và thời điểm UTC.
Lỗi số giây hoặc lý do trả 422 với con trỏ trường.

Migration `V202612130001` tạo bảng revision chỉ thêm, có khóa ngoại ghép tới
recipient. PUT khóa hàng recipient, đọc phiên bản mới nhất rồi ghi số giây cũ
và mới cùng lý do, người sửa, thời điểm. Cùng người sửa gửi lại số giây và lý do
đã cắt khoảng trắng của phiên bản hiện hành thì nhận lại phiên bản đó. Giới hạn nằm
ở hàm `assessment.max_extra_time_seconds`: bằng thời lượng bản phát hành hoặc
86.400 giây khi thời lượng bằng 0.

Start vẫn chỉ tạo lượt trong cửa sổ nửa mở theo D01. Start đọc revision đã
commit mới nhất cho đúng workspace, assignment và học sinh, không lấy khóa
recipient. Lượt làm lưu ID revision và số giây thêm. Hạn cá nhân bằng
`min(startedAt + duration, closesAt) + extraTimeSeconds`. Nếu thời lượng bằng 0,
hạn cơ sở là `closesAt`. CHECK của DB kiểm tra phép tính, giới hạn và quan hệ
với revision. Có thể truy vết hạn cơ sở bằng cách trừ số giây thêm khỏi hạn đã
lưu. API đọc cờ `deadlineExtendedBeyondClose` từ hai mốc thời gian trong
snapshot. Giáo viên sửa cấu hình không thay đổi lượt đã tạo. Event
`attempt.started` mang hạn cá nhân qua trường `deadline` hiện có.

Lượt còn hạn được tiếp tục sau giờ đóng bài. Danh sách bài áp dụng điều kiện
này trước khi đếm và phân trang, dùng quyền theo tài khoản của học sinh.
Thông tin audit cấu hình chỉ xuất hiện ở API giáo viên.

Công việc tiếp theo:

- TM-66 kiểm tra `receivedAt` theo `attempt.deadline` đã lưu. Hàm
  `AttemptPolicyService.submit` hiện tính lại hạn từ policy gốc và sẽ từ chối
  nhầm bài được gia hạn nếu được gọi nguyên trạng.
- Nghỉ giữa giờ sau TM-64. Thời gian nghỉ được duyệt cộng vào hạn cá nhân và
  có thể đi qua giờ đóng bài.
- Sau TM-66, trì hoãn `AFTER_WINDOW_CLOSE` và chặn `MANUAL_RELEASE` trong khi
  còn lượt được gia hạn đang làm để tránh lộ đáp án.
- Cỡ chữ, tương phản và reconnect thuộc công việc tiếp theo.

### Luồng làm bài

- Portal học sinh dùng `startable` từ [danh sách bài được giao](student-assignments.md)
  để hiện nút làm bài và `resumable` để chọn nhãn **Tiếp tục làm bài**.
  Lượt đang làm còn hạn giữ trạng thái OPEN kể cả khi đã dùng hết lượt mới.
  Cả hai thao tác gọi POST với cùng `assignmentId`. Sau 200 hoặc 201, portal mở
  `/attempts/:attemptId`. Trang gọi GET với ID trên URL khi tải lại. Trang hiển thị
  hạn nộp, số lượt và thứ tự câu đã lưu. Phần hiển thị nội dung câu và nhập câu trả lời
  thuộc TM-62. Chuyển bài hết lượt từ tab OPEN sang DONE
  ở mức truy vấn cần một ticket follow-up với read model hoặc truy vấn cross-schema
  được duyệt, vì catalog assessment và dữ liệu attempt thuộc hai module.
- Portal lưu trắc nghiệm và đúng/sai ngay khi chọn. Trả lời ngắn tự lưu sau 600 ms
  ngừng nhập hoặc lưu ngay khi rời ô, nhấn Enter hay chuyển câu. Mỗi câu có tối đa
  một lần ghi đang gửi. Lần ghi tiếp theo dùng bản nháp mới nhất và phiên bản máy
  chủ vừa xác nhận. Lỗi thông thường hiển thị nút thử lại. Khi có xung đột, portal
  thay câu bằng bản máy chủ, cảnh báo và hủy lần ghi đang chờ của câu. Khi kết nối
  lại, portal đọc bản máy chủ và không tự gửi lại lượt ghi đã lỗi kết nối.
  Khi nhận `ATTEMPT_NOT_IN_PROGRESS`, portal khóa ô nhập và dừng hàng đợi. Đếm câu
  đúng/sai đã trả lời khi đủ tất cả ý. Hiển thị tự luận chỉ đọc và loại khỏi mẫu số.
- Nộp bài dùng `POST /attempts/{attemptId}/submit` với `Idempotency-Key` UUID
  và `answerVersions`, gồm phiên bản của các câu đã lưu hoặc đã xóa. Lượt chưa
  từng lưu câu nào gửi map rỗng. Giao dịch nộp khóa cùng dòng lượt làm với autosave
  rồi đối chiếu toàn bộ phiên bản. Nếu khác, portal yêu cầu tải lại bài làm để
  học sinh kiểm tra trước khi xác nhận.
- Core ghi `SUBMITTED`, biên nhận vĩnh viễn và outbox `attempt.submitted` cùng
  giao dịch PostgreSQL. Các câu đã lưu trở thành snapshot cuối khi lượt chuyển
  trạng thái. Sau khi nộp, PUT và DELETE câu trả lời đều trả 409. GET giữ
  `SUBMITTED` và trả `submittedAt`, kể cả sau hạn. TM-67 chấm theo snapshot này.
  Các lượt EXPIRED vẫn tính vào số lượt đã sử dụng.
- Nếu mất phản hồi, portal gửi lại cùng key và map phiên bản. Server trả đúng
  biên nhận và meta của lần nộp đã lưu, kể cả khi retry sau hạn. Cùng key và map
  khác trả `IDEMPOTENCY_KEY_REUSED`. Lần nộp đầu dùng giờ core-service nhận đủ
  body và so theo khoảng đóng từ `startedAt` đến `deadline` trong snapshot.
  Một yêu cầu đến đúng hạn vẫn có thể hoàn tất nếu lượt đó bị đánh dấu
  `EXPIRED` khi giao dịch bắt đầu lượt kế tiếp giành khóa trước.
  Xem [giám sát đồng hồ](../operations/observability.md#đồng-hồ-nộp-bài).
- TM-163 kiểm thử bằng `AttemptIntelligenceOutageApiTests` và `AttemptOutboxRecoveryTests`.
  Khi Kafka không truy cập được và không chạy ClickHouse hay `ai-service`, học sinh
  vẫn bắt đầu, lưu đáp án và nhận biên nhận nộp bài HTTP 200 với `SUBMITTED` và
  `submittedAt`. Core lưu `idempotencyKey` cùng biên nhận trong PostgreSQL. Gửi
  lại cùng key và phiên bản trả đúng biên nhận cũ. GET trả `SUBMITTED` cùng các
  đáp án và `answerVersion` đã nộp.
  Việc nhận điểm khi Kafka, ClickHouse và `ai-service` lỗi và việc bảo đảm không
  chấm hai lần ở tầng chấm điểm chưa được kiểm chứng. TM-67 chạy lại hai bộ test,
  xác nhận mỗi attempt chỉ có một bản ghi điểm và trả được điểm khi Kafka tắt.
- Portal dùng ô giữ chỗ cho ảnh trong đề và hiển thị văn bản của liên kết. PO tạo ticket
  tiếp theo cho endpoint đọc ảnh học sinh. Quyền đọc cần kiểm tra đúng workspace,
  attempt thuộc sở hữu của học sinh và media thực sự có trong nội dung snapshot của attempt đó.
- Kiểm tra eligibility hiện hành xác minh người nhận bài và ghi danh. TM-185 tiếp nhận
  chính sách và kiểm tra đồng ý của người giám hộ trước khi triển khai thu dữ liệu cho
  nhóm học sinh cần sự đồng ý. Xem [D21-TM-171](../process/decision-register.md#d21-tm-171).
- TM-65 đang Done trên Jira và phần reconnect chưa có code trong repo tại thời điểm bàn
  giao. Reconnect sẽ thêm gate `AttemptPolicyEnforcement.reconnect` vào GET hoặc một
  endpoint riêng, giữ DTO hiện có. TM-61 cung cấp GET chỉ đọc và dùng nguyên deadline
  khi đọc lại.
