# Quản trị tenant và tài khoản (TM-109)

API nền tảng cho System Admin. Mọi endpoint dưới `/api/v1/admin` yêu cầu claim
`SYSTEM_MANAGE` **và** tài khoản ACTIVE có membership ACTIVE `SYSTEM_ADMIN` trong
workspace PLATFORM, với quyền SYSTEM_MANAGE hiện hành sau GRANT/DENY. Controller
và application service đều kiểm tra database mỗi request (D24); claim tự khai hoặc
membership vừa bị đình chỉ không cấp quyền. Không có quyền support đọc riêng.

## API cho admin-web

| Method | Path sau `/api/v1/admin` | Kết quả trong `data` |
| --- | --- | --- |
| GET | `/accounts?q=&status=&limit=20` | `AdminAccountSummary[]` |
| GET | `/accounts/{accountId}/scope` | `AccountScope` |
| POST | `/accounts/{accountId}/lock` | `PlatformAdminAction` |
| POST | `/accounts/{accountId}/unlock` | `PlatformAdminAction` |
| GET | `/tenants?q=&type=&status=&limit=20` | `AdminTenantSummary[]` |
| GET | `/tenants/{workspaceId}/scope` | `TenantScope` |
| POST | `/tenants/{workspaceId}/lock` | `PlatformAdminAction` |
| POST | `/tenants/{workspaceId}/unlock` | `PlatformAdminAction` |
| GET | `/actions?accountId=&workspaceId=&limit=20&cursor=` | `PlatformAdminActionPage` |

Các response thành công dùng `ApiResponse`; lỗi dùng `application/problem+json`,
`code`, `detail`, `correlationId` và `errors` cho validation. Xem schema, nullable
fields và examples trong [OpenAPI](../../contracts/openapi/openapi-skeleton.yaml).

- Tìm kiếm literal substring không phân biệt hoa/thường, cả `%`, `_`, `\` được escape;
  tìm email/displayName hoặc tên/slug. Query trim tối thiểu 2 ký tự hoặc có ít nhất
  một filter; query tối đa 254 ký tự. Limit tìm kiếm 1–50; danh sách audit 1–100.
- Filter account status: ACTIVE, SUSPENDED, PENDING_VERIFICATION, DISABLED.
  Tenant status: ACTIVE, SUSPENDED; type: PERSONAL, ORGANIZATION, PLATFORM, ACCOUNT.
- Mọi POST có body `{"reason":"Xử lý sự cố theo yêu cầu hỗ trợ."}`.
  Lý do trim, không rỗng, tối đa 500 ký tự. UI phải mở xác nhận và chỉ POST sau
  khi admin xác nhận; API nhận POST này làm xác nhận thao tác. Không có token xác
  nhận riêng hoặc yêu cầu nhập lại tên. Gửi lại khi trạng thái đã đổi trả 409,
  không tạo thêm audit. Không cần Idempotency-Key.
- Scope GET không có body/lý do, không ghi audit lượt đọc. `latestAction` nullable,
  gồm `actionType`, `reason`, `actor: {id,email}`, `previousStatus`, `newStatus`,
  `occurredAt` và target. UI hiển thị lý do trong phần tóm tắt, lịch sử qua `/actions`.
- Account scope gồm memberships (kể cả inactive), trạng thái workspace, role,
  effectivePermissionsByWorkspace và platformAdmin. Tenant scope gồm số account
  phân biệt theo role/status và owners ACTIVE của ORGANIZATION. Một người nhiều
  role có thể xuất hiện trong nhiều nhóm; không cộng các nhóm để suy ra tổng số.
- `activeWorkspaceCount` đếm workspace ACTIVE có membership ACTIVE;
  `activeMemberCount` đếm account ACTIVE có membership ACTIVE.
- Audit sắp xếp `(occurredAt DESC, id DESC)`, cursor opaque URL-safe, dùng lại cùng
  filter; `hasMore`, `nextCursor` phục vụ nút xem thêm. Hai filter target kết hợp AND.
  Thời gian UTC/ISO 8601; UI hiển thị Asia/Ho_Chi_Minh.

## Khóa và mở khóa

Account chỉ chuyển ACTIVE → SUSPENDED hoặc SUSPENDED → ACTIVE. Không chuyển
PENDING_VERIFICATION/DISABLED. Khóa thu hồi toàn bộ refresh-token/session, nên
access token đang tồn tại bị từ chối ngay request kế tiếp bởi ActiveSessionJwtValidator.
Mở khóa cho phép đăng nhập mới, không khôi phục token đã thu hồi.

Không tự khóa tài khoản (`409 ADMIN_SELF_LOCK_FORBIDDEN`), không khóa admin
PLATFORM ACTIVE cuối cùng (`409 LAST_PLATFORM_ADMIN`). Các thao tác ghi lấy khóa
membership SYSTEM_ADMIN theo ID trước target row và kiểm tra lại actor sau chờ,
ngăn hai admin khóa lẫn nhau đồng thời. Guard cuối cùng vẫn được giữ độc lập;
với một admin duy nhất, self-lock bị chặn trước guard này.

Chỉ PERSONAL và ORGANIZATION được chuyển ACTIVE ↔ SUSPENDED. Whitelist tại
service và CHECK database giữ PLATFORM/ACCOUNT luôn ACTIVE. Cả lock và unlock
hai loại này trả `422 TENANT_LOCK_NOT_ALLOWED`; hãy khóa account khi cần. Search
và scope vẫn hỗ trợ cả bốn loại. UI vô hiệu thao tác với PLATFORM/ACCOUNT.

Khóa tenant không đình chỉ từng membership, không thu hồi session của thành viên,
không gửi email, không xóa dữ liệu. Các truy vấn effective permission loại workspace
SUSPENDED ở cả role branch và GRANT branch, nên các endpoint dùng
`tenantAuthorization.hasPermission`/`RbacStore.hasEffectivePermission` trả generic
403 ở request kế tiếp. Token phát hành mới không mang quyền của workspace đó.
Sau mở khóa quyền membership hiện hành có hiệu lực trở lại, kể cả với token cũ.

## Audit và lọc dữ liệu

Migration `V202611230001__platform_tenant_account_administration.sql` thêm status
workspace và bảng `identity.platform_admin_actions`. Status, thu hồi session và
append audit nằm trong cùng transaction. Audit chứa actor, target, status trước/sau,
lý do, thời điểm và correlation ID từ filter; chỉ ghi thao tác thành công. Trigger
`identity.reject_audit_mutation()` cấm UPDATE/DELETE. FK RESTRICT ngăn hard-delete
account/workspace đã được tham chiếu; cần tính đến retention sau này.

DTO theo whitelist: không trả passwordHash, googleSubject, avatarMediaId, token,
internal claims. Full email chỉ dành cho platform admin đã kiểm tra database.
Không log email hoặc reason. Lý do là nội dung admin nhập, cần tránh đưa bí mật
vào đó. Endpoint audit cũng có cùng kiểm soát quyền.

Mã lỗi: 403 PLATFORM_ADMIN_REQUIRED hoặc ACCESS_DENIED; 404 ADMIN_TARGET_NOT_FOUND;
409 ADMIN_STATE_CONFLICT/LAST_PLATFORM_ADMIN/ADMIN_SELF_LOCK_FORBIDDEN;
422 VALIDATION_ERROR/TENANT_LOCK_NOT_ALLOWED; 400 INVALID_REQUEST/INVALID_JSON;
401 khi không có phiên hợp lệ.

## Giới hạn cần review

Đây không phải global tenant kill-switch. Đã rà soát các caller membership:

- AccountLookupService và StudentAccessService.canJoinClassroom/canRestoreClassroomEnrollment
  kết hợp role với effective permission nên được chặn; AccountDirectoryService cũng vậy.
- MemberManagementService, InvitationService, ClassroomService dùng role bổ sung
  bên trong luồng đã kiểm tra permission. Không thay đổi semantics role tại đây.
- StudentAccessService.isSuspended chỉ kiểm tra membership, không status workspace;
  các luồng truy cập qua enrollment (ADR-007) cần được xem xét riêng, không được
  tuyên bố chặn toàn bộ chỉ nhờ SQL effective permission.
- GuardianAccessService kiểm tra quyền của workspace phụ huynh và active link/account
  học sinh, không biến việc khóa ORGANIZATION thành thu hồi mọi quyền phụ huynh.
- TenantContextFilter chỉ chọn tenant từ claims; AuthService/SessionIssuer/
  AccountViewAssembler vẫn có thể liệt kê membership của workspace bị khóa, nhưng
  effective permissions của workspace bị loại khỏi token mới.
- OrganizationController.create dùng hasAnyRole, không phụ thuộc workspace cũ;
  khóa một tenant không cấm account tạo tổ chức mới nếu còn quyền theo flow hiện tại.
- RbacController và PlanAdminController cũ giữ nguyên cơ chế claim, ngoài phạm vi TM-109.

Không sửa frontend trong phần backend này. Agent UI tiếp theo dùng contract trên,
cần triển khai dialog xác nhận, trạng thái pending/lỗi và làm mới scope/directory sau POST.
