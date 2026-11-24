# Cờ tính năng vận hành (TM-110)

Feature flag điều khiển rollout/rollback kỹ thuật. `subscription.FeatureCode` là quyền thương mại
của gói: flag không thay thế entitlement, và không tự cấp quyền hay bỏ qua tenant authorization.
Chưa có consumer nghiệp vụ; dùng public port `FeatureFlagQueryUseCase` để tích hợp sau.

## Quy tắc đánh giá

Trong cùng môi trường: quy tắc tenant (workspace) > quy tắc toàn môi trường > OFF.
Tạo cờ luôn ở revision 1, không có quy tắc, mặc định OFF cho cả tính năng P1/P2 chưa hoàn thiện.
Không seed mã cờ cụ thể khi chưa có danh mục được duyệt. ON/OFF đặt quy tắc; INHERIT xóa quy tắc
đã có, và bị từ chối nếu quy tắc không tồn tại. Mỗi lần ghi tăng revision, kể cả đặt lại cùng giá trị.
Không hỗ trợ xóa cờ, archive, kill switch có giá trị an toàn ON, hoặc phát domain event/outbox.

## API cho admin-web

Base `${teachmate.api.prefix}/feature-flags` (mặc định `/api/v1/feature-flags`). Tất cả endpoint
cần JWT có `PERMISSION_SYSTEM_MANAGE`; application service cũng kiểm tra authority.
Dùng success envelope `data` và Problem JSON chuẩn; không cần header `X-Tenant-Id`.

| Method | Path | Dữ liệu |
| --- | --- | --- |
| GET | `/feature-flags` | Danh sách summary, môi trường hiện hành, trạng thái và số quy tắc |
| POST | `/feature-flags` | `{key,name,description?,reason}` → 201 Detail |
| GET | `/feature-flags/{flagKey}` | Detail và toàn bộ quy tắc |
| PUT | `/feature-flags/{flagKey}/rules` | `{expectedRevision,environment,tenantId?,state,reason}` → Detail |
| GET | `/feature-flags/changes?flagKey=&limit=20&cursor=` | `{items,nextCursor,hasMore}`; limit 1–100, bỏ cursor ở trang đầu |
| GET | `/feature-flags/{flagKey}/evaluation?tenantId=` | `{key,enabled,source,environment}` |

`key` phải khớp `^[A-Z][A-Z0-9_]{2,63}$`. Mỗi thao tác ghi bắt buộc lý do không rỗng, tối đa
500 ký tự. Lịch sử append-only ghi actor, reason, environment/tenant, before/after trong cùng
transaction với thay đổi. Cursor sắp theo `(changedAt DESC,id DESC)`; không dùng offset.

`FEATURE_FLAG_KEY_TAKEN` (409): mã đã tồn tại. `FEATURE_FLAG_CONFLICT` (409): revision cũ;
UI tải lại detail, yêu cầu người dùng xác nhận lại ý định và lý do, không tự retry ghi đè.
`FEATURE_FLAG_NOT_FOUND` (404), `FEATURE_FLAG_KEY_INVALID`, `FEATURE_FLAG_TENANT_NOT_FOUND`,
`FEATURE_FLAG_RULE_INVALID` (422). Validation trường trả JSON Pointer trong `errors[].field`.

## Môi trường và fail-safe

`FEATURE_FLAG_ENVIRONMENT`: LOCAL, TEST, DEMO, PRODUCTION; mặc định trống. Trống hoặc sai cấu hình
không làm startup thất bại: trả FAIL_SAFE/OFF, environment null. Local example dùng LOCAL,
test dùng TEST, VPS demo đặt DEMO. Quy tắc môi trường khác chỉ nằm trong DB deployment hiện tại;
đặt PRODUCTION trên demo không ảnh hưởng DB production.

Port `FeatureFlagQueryUseCase.evaluate(key,tenantId)` và `isEnabled(key,tenantId)` đọc DB mỗi lần;
không có TTL cache nên toggle có hiệu lực ở lần đọc tiếp theo sau commit. TenantId là workspace ID,
được xác minh qua public identity port khi ghi quy tắc. Consumer vẫn phải kiểm tra quyền nghiệp vụ.

Preview evaluation dùng cùng policy với public port (key không tồn tại trả 200/FAIL_SAFE,
GET detail và PUT rule vẫn trả 404). Preview không mở transaction ngoài để lỗi DB không
biến fallback thành lỗi rollback transaction.

Key thiếu/sai/không tồn tại hoặc môi trường không hợp lệ → FAIL_SAFE/OFF. Nếu store lỗi thì dùng
last-known-good của đúng `(key,tenantId,environment)` khi có, giữ nguyên source thành công; nếu
không có thì FAIL_SAFE/OFF. Map chỉ trong bộ nhớ từng instance, giới hạn 10.000 mục rồi xóa khi
thêm khóa mới vượt giới hạn; restart mất fallback. Cờ từng ON có thể vẫn ON khi store lỗi:
đây là policy last-known-good, không bảo đảm rollback trong lúc DB ngừng hoạt động. Không fallback
sang môi trường hoặc tenant khác. WARN chỉ chứa key đã validate và loại lỗi, không log tenant/token.

Migration `V202611240001` tạo schema `feature_flag`, không sửa migration cũ. PostgreSQL >=15
cần thiết cho UNIQUE NULLS NOT DISTINCT; Compose local và demo hiện dùng PostgreSQL 17.10.
Quyền admin theo authority JWT khớp subscription precedent; cần review cơ chế thu hồi claim theo D24
ở tầng bảo mật platform. Không thêm endpoint công khai cho teacher/student/parent trong TM-110.
