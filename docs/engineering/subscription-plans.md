# Gói dịch vụ và quyền dùng

**Gói dịch vụ** có mã ổn định, tên và đối tượng: TEACHER dành cho workspace PERSONAL; CENTER/ENTERPRISE dành cho ORGANIZATION. Điều khoản gồm các tính năng được bật và đủ mọi hạn mức trong danh mục; tính năng không bật mặc định bị từ chối. Hạn mức là số nguyên không âm hoặc không giới hạn, không dùng số âm làm ký hiệu.

**Phiên bản** giữ điều khoản và ghi chú thay đổi tại một thời điểm. Tạo gói đồng thời tạo phiên bản 1; đổi điều khoản phải nối phiên bản mới, không sửa/xóa phiên bản cũ. Mỗi thao tác quản trị thành công ghi audit bất biến với người thực hiện, thời gian và dữ liệu trước/sau trong cùng transaction.

**Ngày hiệu lực** lưu theo UTC, nhập/hiển thị theo Asia/Ho_Chi_Minh. Bỏ effectiveFrom nghĩa là áp dụng ngay bằng giờ server; không gửi giờ trình duyệt cho trường hợp này. Ngày hẹn phải từ hiện tại và sau phiên bản mới nhất. Phiên bản hiện hành có ngày hiệu lực lớn nhất không vượt quá thời điểm xem; phiên bản tương lai chưa được áp dụng. Khi đến hạn, các workspace dùng gói chuyển sang điều khoản mới.

**Q6 — chống gửi trùng và sửa chồng:** tạo gói dùng mã unique; gửi lại trả 409 PLAN_CODE_TAKEN. Tạo phiên bản bắt buộc gửi expectedLatestVersion ≥ 1 bằng phiên bản mới nhất đang xem; lệch với server trả 409 PLAN_VERSION_CONFLICT. Hai POST này không dùng Idempotency-Key. UI khóa nút khi đang gửi; gặp 409 thì thông báo và tải lại chi tiết trước khi thử tiếp.

**R6 — không khóa chức năng lõi và học sinh:** lớp học, ghi danh, soạn câu hỏi thủ công, soạn đề thủ công và mọi thao tác của học sinh không nằm trong danh mục tính năng có thể khóa. Học sinh hưởng quyền theo workspace ghi danh, không phải mua gói riêng.

**Hạ hạn mức không bao giờ xóa dữ liệu.** TM-106 kiểm tra quyền dùng và chặn thêm mới khi đạt hạn mức, không xóa hay khóa dữ liệu đang có. TM-105 định nghĩa gói/quyền dùng; TM-106 bổ sung đếm usage và enforcement tại API. Cách đếm học sinh hoạt động thuộc TM-107.

**Gói mặc định khác subscription:** admin chọn gói mặc định cho PERSONAL và ORGANIZATION, có kiểm tra đúng đối tượng. Đây là lựa chọn dùng khi chưa có subscription riêng. TM-108 quản lý subscription/gán gói cho từng workspace và cho phép gói riêng ghi đè mặc định; trạng thái trial/active/paused/expired/cancelled, giá và hóa đơn không được triển khai trong TM-105.

**Quản trị:** API quản lý gói yêu cầu SYSTEM_MANAGE; entitlement theo workspace có contract SUBSCRIPTION_READ. Học sinh/phụ huynh không được xem màn quản lý gói.
Học sinh/phụ huynh gọi `GET /subscription/entitlement` trong workspace của mình nhận HTTP 403.

## TM-106 — Kiểm tra quyền dùng tại API

Quyền dùng được phân giải theo workspace và phiên bản gói đã có hiệu lực (UTC), không theo gói cá nhân của học sinh. `EntitlementResolver` dùng subscription riêng đang có hiệu lực (`TRIAL`/`ACTIVE`, nguồn `SUBSCRIPTION`); khi không có hoặc không còn hiệu lực, dùng gói mặc định (`DEFAULT_PLAN`) theo TM-108. Thiếu gói hoặc phiên bản hiệu lực trả 503 `ENTITLEMENT_UNAVAILABLE`, không lộ lỗi hạ tầng. Guard chạy sau kiểm tra quyền nghiệp vụ hiện hành và không yêu cầu `SUBSCRIPTION_READ`.

| Thao tác | Quyền dùng | Lỗi |
| --- | --- | --- |
| Tạo lớp, cả endpoint legacy; sao chép lớp | CLASSROOMS | 409 PLAN_QUOTA_REACHED |
| Bắt đầu nhập câu hỏi Word mới (replay cùng Idempotency-Key của upload đã nhận vẫn trả import cũ) | QUESTION_IMPORT | 403 PLAN_FEATURE_NOT_INCLUDED |
| Lưu ma trận; sinh đề từ ma trận, kể cả replay | ASSESSMENT_BLUEPRINT | 403 PLAN_FEATURE_NOT_INCLUDED |
| Chấp nhận lời mời thêm staff mới; đổi REVIEWER sang staff; kích hoạt lại staff | TEACHER_SEATS | 409 PLAN_QUOTA_REACHED |

Lỗi feature có extension `feature`; lỗi quota có `quota`, `limit`, `used`. Tất cả dùng `application/problem+json`, thông báo tiếng Việt và `correlationId`. Không dùng 402 hay paywall cá nhân. AI_CONCEPT_MAPPING chưa có API nên chưa có điểm enforcement.

**Không chặn:** mọi thao tác học sinh, ghi danh/roster/lời mời lớp, đọc/sửa/lưu trữ lớp hiện có, soạn câu hỏi/đề thủ công, đọc/kiểm duyệt/tải nguồn/retry import hiện có và đọc ma trận. Hạ gói không xóa hay khóa dữ liệu. Retry import không tạo thêm usage gói trong story này. Chỉ gửi lời mời staff chưa chiếm seat; chấp nhận mới là điểm kiểm tra quyết định.

**Cách đếm đã chốt:** CLASSROOMS là số lớp `ACTIVE` trong workspace. TEACHER_SEATS là số tài khoản khác nhau có membership `ACTIVE` thuộc ORG_OWNER, ORG_MANAGER hoặc TEACHER trong workspace; một người có nhiều vai trò chỉ dùng một seat. REVIEWER không dùng seat. Thêm vai trò cho người đã có staff membership ACTIVE không dùng seat mới. Danh sách vai trò nằm tại `StaffSeatRoles.ALL`.

**Chống vượt hạn mức đồng thời:** transaction tạo/sao chép lớp lấy PostgreSQL advisory transaction lock theo workspace với `hashtextextended(workspaceId, 106)`, rồi đếm, kiểm tra và ghi trong cùng transaction. Chấp nhận lời mời staff dùng cùng chiến lược với salt 107; kiểm tra staff hiện có sau khi lấy khóa. Khóa tự nhả khi commit/rollback. Các cập nhật không tăng usage không cần khóa này.

**API cho giao diện:** `GET /subscription/entitlement` vẫn yêu cầu SUBSCRIPTION_READ và trả toàn bộ danh mục. Các field bổ sung tương thích ngược gồm top-level `measuredAt` (UTC ISO 8601) và mỗi quota có `used`, `measuredAt`, `usageStatus`. Số đo là snapshot phục vụ hiển thị, không bảo đảm giữ chỗ cho thao tác sau đó; API ghi luôn kiểm tra lại.

- `REACHED`: đã dùng bằng/vượt hạn mức, kể cả hạn mức 0.
- `NEAR_LIMIT`: chưa đạt giới hạn và đã dùng từ `ceil(limit × 80%)`; ngưỡng 80% đã được chủ sản phẩm chấp thuận.
- `OK`: còn dưới ngưỡng; hạn mức không giới hạn luôn OK nếu có số đo.
- `UNMEASURED`: chưa có số đo; `used` và `measuredAt` là null. ACTIVE_STUDENTS giữ trạng thái này và không enforcement cho đến TM-107/D23, kể cả khi gói đặt hạn mức 0.

Index `(workspace_id, status, created_at)` đã tồn tại từ migration V202609250003, không cần thêm migration hoặc quyền mới cho TM-106. Backend không thay đổi frontend; giao diện có thể dùng trực tiếp `usageStatus` và hiển thị `detail` của lỗi.
