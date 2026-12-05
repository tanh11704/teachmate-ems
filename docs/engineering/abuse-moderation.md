# Kiểm duyệt lạm dụng (TM-111)

Backend nhận báo cáo về tài khoản, gom báo cáo vào hồ sơ và cung cấp API cho người kiểm duyệt
xem bằng chứng, ra quyết định, gửi thông báo và xử lý khiếu nại.

## API

| Method | Đường dẫn sau `/api/v1` | Kết quả trong `data` |
| --- | --- | --- |
| POST | `/abuse-reports` | Biên nhận `{id, createdAt, status: "RECEIVED"}` |
| GET | `/admin/moderation/cases?status=&limit=&cursor=` | Trang hồ sơ `{items, nextCursor, hasMore}` |
| GET | `/admin/moderation/cases/{caseId}` | Hồ sơ, đối tượng, báo cáo, quyết định và khiếu nại |
| POST | `/admin/moderation/cases/{caseId}/decisions` | Quyết định đã ghi |
| GET | `/admin/moderation/appeals?status=&limit=&cursor=` | Trang khiếu nại `{items, nextCursor, hasMore}` |
| POST | `/admin/moderation/appeals/{appealId}/resolution` | Khiếu nại đã giải quyết |
| GET | `/moderation/me/decisions` | Danh sách quyết định dành cho tài khoản đăng nhập |
| POST | `/moderation/me/decisions/{decisionId}/appeals` | `{id, status, createdAt, resolvedAt}` của khiếu nại |
| GET | `/moderation/me/notices?page=0&size=20` | Inbox kiểm duyệt `{items, page, size, hasNext}` |
| GET | `/moderation/me/notices/{id}` | Nội dung thông báo kiểm duyệt |
| PUT | `/moderation/me/notices/{id}/read` | Thông báo kiểm duyệt với `readAt` |

Đường dẫn thực tế dùng `teachmate.api.prefix`. Thành công trả HTTP 200 với `ApiResponse`.
Lỗi dùng `application/problem+json`, mã ổn định, correlation ID và JSON Pointer khi có lỗi
validation. Thời gian trao đổi theo UTC/ISO 8601. Portal hiển thị theo `Asia/Ho_Chi_Minh`.
Xem payload và ví dụ trong [OpenAPI](../../contracts/openapi/openapi-skeleton.yaml) và
[bộ ví dụ contract](../../contracts/examples/openapi-contract-cases.yaml).

- Gửi báo cáo với `{targetType, targetId, category, description?}`. Chỉ nhận `ACCOUNT`.
  Nhóm lý do gồm `HARASSMENT`, `SPAM`, `INAPPROPRIATE_CONTENT`, `IMPERSONATION`, `OTHER`.
  Mô tả văn bản tối đa 1.000 ký tự. Giá trị `targetType` khác `ACCOUNT` và mô tả
  quá dài trả `422 VALIDATION_ERROR` tại `/targetType` hoặc `/description`.
  API chấp nhận JSON với mô tả văn bản. Tự báo cáo trả `422 MODERATION_SELF_REPORT`.
- Danh sách hồ sơ và khiếu nại nhận `limit` từ 1 đến 100, mặc định 20. Hồ sơ sắp xếp theo
  `(openedAt DESC, id DESC)`, khiếu nại theo `(createdAt DESC, id DESC)`. Gửi lại
  `nextCursor` nguyên vẹn với cùng bộ lọc. `topCategory` là nhóm lý do có nhiều báo cáo
  nhất trong hồ sơ, ưu tiên theo mã nhóm khi bằng nhau.
- Ra quyết định với `{action, reason, expectedVersion}`. Lý do bắt buộc, tối đa 500 ký tự.
  Lấy `expectedVersion` từ hồ sơ đã xem. Báo cáo đến sau làm tăng phiên bản.
  `409 MODERATION_STATE_CONFLICT` yêu cầu tải lại hồ sơ trước khi xác nhận lại.
- Gửi khiếu nại với `{statement}` bắt buộc và tối đa 1.000 ký tự. Giải quyết bằng
  `{outcome: "UPHOLD" | "OVERTURN", reason}`. Lý do giải quyết bắt buộc, tối đa 500 ký tự.
- Inbox kiểm duyệt lấy tài khoản ACTIVE từ JWT và chỉ đọc thông báo người đó sở hữu.
  Portal có thể gọi đường dẫn `/moderation/me/notices` trực tiếp, kể cả khi không có
  ngữ cảnh lớp học. Đánh dấu đã đọc nhiều lần giữ thời điểm đọc đầu tiên.

## Trạng thái và quyền

- Mọi tài khoản ACTIVE đã xác minh có thể báo cáo tài khoản khác, kể cả học sinh báo cáo giáo viên.
  Nội dung báo cáo có thể liên quan đến hành vi, tên hiển thị hoặc ảnh đại diện.
  Hồ sơ gia sư hoặc câu hỏi sẽ cần issue riêng cùng migration và contract khi mở rộng phạm vi.
  Quyết định của người khác và ID quyết định không tồn tại
  đều trả `MODERATION_APPEAL_NOT_ALLOWED` khi gửi khiếu nại.
- API kiểm duyệt ở cấp nền tảng. `MODERATION_MANAGE` được cấp mặc định cho
  `SYSTEM_ADMIN`. HTTP kiểm tra claim và quyền hiện hành. Use case kiểm tra tài khoản,
  membership ACTIVE trong workspace PLATFORM và quyền từ database theo D24.
  `LOCK` và đảo `LOCK` yêu cầu thêm `SYSTEM_MANAGE`.
- Hồ sơ bắt đầu ở `OPEN`. `WARN`, `HIDE_AVATAR`, `LOCK` chuyển sang `RESOLVED`.
  `DISMISS` chuyển sang `DISMISSED`. `WARN` lưu quyết định với thông điệp công khai
  trong danh sách của tài khoản. `HIDE_AVATAR` bỏ liên kết ảnh đại diện để hiển thị
  ảnh mặc định và giữ object media. `LOCK` dùng TM-109 để chuyển tài khoản sang
  `SUSPENDED` và thu hồi phiên hiện tại, với các guard tự khóa và bảo vệ admin cuối.
  URL media cũ vẫn theo quy tắc truy cập và bộ đệm của module media.
- Tài khoản chịu quyết định `WARN`, `HIDE_AVATAR` hoặc `LOCK` được nộp một khiếu nại.
  Cửa sổ kết thúc đúng 14 ngày sau `decidedAt`, tại thời điểm `appealDeadline`.
  Khiếu nại chuyển `OPEN → UPHELD | OVERTURNED`. Người ra quyết định gốc và
  người khiếu nại không được xét khiếu nại đó.
- `OVERTURN` thêm quyết định `REVERSE` và giữ quyết định gốc trong lịch sử.
  Với `HIDE_AVATAR`, người dùng có thể tải lại ảnh. Với `LOCK`, TM-109 mở khóa
  nếu lần khóa gốc vẫn đang có hiệu lực. Nếu tài khoản đã mở khóa hoặc có lệnh khóa mới,
  khiếu nại vẫn có thể đảo quyết định gốc và giữ trạng thái tài khoản hiện hành.
  Tài khoản đang `SUSPENDED` bị chặn truy cập cả danh sách cá nhân và API nộp khiếu nại.

## Dữ liệu và audit

- Biên nhận và lỗi gửi báo cáo chỉ cung cấp thông tin cần để sử dụng endpoint. Chi tiết
  hồ sơ của moderator có UUID, tên hiển thị và trạng thái của tài khoản bị báo cáo.
  Mỗi báo cáo chỉ có nhóm lý do, mô tả và thời điểm. Tên người báo cáo có thể xuất hiện
  trong văn bản do chính họ nhập, vì vậy người dùng nên tránh chèn dữ liệu riêng tư
  và portal cần hiển thị nội dung này dưới dạng văn bản thuần.
- Chỉ moderator thấy email của người ra quyết định và người xét khiếu nại. Danh sách
  cá nhân trả thông điệp chung theo hành động, thời hạn và trạng thái khiếu nại tối thiểu.
  Lý do nội bộ, mô tả báo cáo và lời trình bày khiếu nại được giới hạn cho moderator.
  Chỉ nhập lý do xử lý cần thiết, tránh đưa danh tính người báo cáo hoặc bí mật vào lý do.
- Migration `V202612050001__create_abuse_moderation.sql` tạo schema `moderation`,
  các index và quyền RBAC. Quyết định là append-only. Audit TM-112 ghi nguồn
  `MODERATION` trong cùng transaction với thay đổi, với trạng thái, hành động và
  lý do của moderator. Mô tả báo cáo, lời trình bày và ID người báo cáo không được
  chép vào audit. Thao tác TM-109 phát sinh thêm audit `PLATFORM_ADMIN` cùng correlation ID.
  Các UUID tài khoản trong schema moderation theo hướng lưu vết của ADR-008.
- Số lượng báo cáo chỉ dùng để biểu diễn hồ sơ. Cảnh cáo, ẩn ảnh, khóa tài khoản và
  đảo quyết định đều cần hành động rõ ràng của moderator có quyền.

## Thông báo

- Tài khoản chịu quyết định nhận notice khi có `WARN`, `HIDE_AVATAR`, `LOCK` và khi
  khiếu nại được giải quyết. Sau khi mở khóa, người dùng đọc được notice LOCK trong inbox.
  Notice dùng nội dung công khai cố định, không mang lý do nội bộ, mô tả hay email moderator.
- Khi hồ sơ đóng, mỗi người báo cáo nhận một notice với tiêu đề “Báo cáo của bạn đã được xử lý”
  và nội dung “Cảm ơn bạn đã giúp giữ TeachMate an toàn.”. Dedupe theo hồ sơ và người nhận.
  Nội dung dùng chung cho `RESOLVED` và `DISMISSED`. Kết quả khiếu nại chỉ thông báo cho
  tài khoản đã nộp khiếu nại.
- Migration `V202612050002__moderation_notices.sql` lưu notice `MODERATION` tại workspace
  PLATFORM. `emailStatus` của notice in-app là `SKIPPED`. Inbox giao bài
  `/notifications` tiếp tục yêu cầu ngữ cảnh học sinh và có thể hiển thị notice kiểm duyệt
  của chính học sinh. Inbox `/moderation/me/notices` phục vụ mọi vai trò và chỉ có notice kiểm duyệt.
- Chỉ `LOCK` tạo email. Bản ghi chờ gửi được ghi cùng transaction với quyết định
  và khử trùng theo `decisionId`. Worker chỉ thấy bản ghi sau commit và tra địa chỉ
  đã xác minh lúc gửi, kể cả khi tài khoản đang bị khóa. Email dùng mẫu cố định,
  hướng dẫn liên hệ hỗ trợ và ghi hạn theo `Asia/Ho_Chi_Minh`.
- Bật `NOTIFICATION_MAIL_ENABLED=true` và cấu hình SMTP để worker gửi email.
  Worker dùng batch, backoff và giới hạn số lần thử hiện có của TM-103. Lỗi gửi
  ghi correlation ID và số lần thử, giữ quyết định đã commit. Một quyết định chỉ có một
  bản ghi gửi. SMTP có thể gửi lại nếu kết nối bị mất sau khi máy chủ mail đã nhận
  nhưng trước khi ứng dụng ghi trạng thái `SENT`.

## Khiếu nại khi đang bị khóa

1. Người dùng liên hệ kênh hỗ trợ theo hướng dẫn trong email LOCK. Nhân viên hỗ trợ
   xác minh danh tính qua hộp thư đã xác minh của tài khoản.
2. Chuyển ticket cho một SYSTEM_ADMIN có `SYSTEM_MANAGE` và khác người ra quyết định
   gốc. Nếu chấp nhận mở khóa để xét khiếu nại, admin dùng TM-109 và ghi mã ticket
   trong lý do mở khóa. TM-109 ghi audit `PLATFORM_ADMIN`.
3. Người dùng đăng nhập lại và nộp khiếu nại ở `/moderation/me/decisions/{decisionId}/appeals`
   trước `appealDeadline` gốc. Một moderator độc lập xét và ghi nhận kết quả chính thức.

Quy trình hỗ trợ đang là bước thủ công. Nếu hỗ trợ hoàn tất sau hạn, API hiện vẫn áp dụng
hạn 14 ngày. Issue tiếp theo có thể bổ sung endpoint ghi khiếu nại thay mặt người dùng
sau khi xác minh danh tính.

## Chống spam

Index chỉ cho phép một hồ sơ mở cho mỗi đối tượng. Một người có thể có một báo cáo
trong hồ sơ đó. Báo cáo trùng trả `409 MODERATION_REPORT_DUPLICATE` và không tính vào hạn mức.
Sau khi hồ sơ cũ đóng, báo cáo mới có thể mở hồ sơ khác. Bộ giới hạn dùng khóa theo
người báo cáo và cửa sổ cố định. Lượt tra ID không tồn tại cũng tính vào hạn mức để
hạn chế dò tài khoản. Trong hạn mức, ID không tồn tại trả `404 MODERATION_TARGET_NOT_FOUND`. Vượt giới hạn
trả `429 MODERATION_REPORT_RATE_LIMITED` cùng header `Retry-After` tính bằng giây
và database rollback báo cáo. Redis là bộ giới hạn mặc định của hệ thống. Khi
Redis không khả dụng, bộ giới hạn từ chối nhận và hẹn thử lại.

| Cấu hình | Mặc định |
| --- | --- |
| `teachmate.moderation.report-limit.capacity` | 10 |
| `teachmate.moderation.report-limit.window` | `PT24H` |

## Tích hợp portal và việc theo dõi

- Admin-web mở được hồ sơ gốc ngay từ hàng đợi khiếu nại để đối chiếu bằng chứng và lý do.
  Slice D1 thêm hành động báo cáo ở
  roster giáo viên và menu tài khoản của học sinh, phụ huynh. Menu chỉ cho chọn tài khoản
  đã hiển thị với người dùng. Ba portal dùng API quyết định, khiếu nại và inbox ở trên.
  Teacher dùng `studentId` từ roster. Parent dùng `studentId` của con đã liên kết.
  Student dùng `counterpartAccountId` của phụ huynh đang hoạt động trên liên kết còn hiệu lực.
  API liên kết học sinh bổ sung trường tùy chọn này để giao diện gửi đúng ID tài khoản.
- Thu hồi URL ảnh cũ là mục theo dõi của module media. TM-111 gỡ liên kết ảnh để trả về
  ảnh đại diện mặc định, URL cũ tiếp tục theo quyền truy cập và bộ đệm hiện hành.
- **Chờ PO và Privacy** chốt lịch lưu giữ. Quyết định tạm thời là giữ toàn bộ dữ liệu.
  Đề xuất để Privacy cân nhắc là ẩn danh hóa mô tả của hồ sơ đã đóng sau 12 tháng và giữ
  quyết định, audit theo ADR-008.
