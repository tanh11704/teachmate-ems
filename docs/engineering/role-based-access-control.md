# Role-based access control

RBAC của ExamTwin áp dụng nguyên tắc từ chối mặc định. Role thuộc về một membership trong một
workspace, không thuộc trực tiếp về account. Một account có thể có nhiều role trong nhiều workspace.

## Vai trò

| Role | Phạm vi chính |
| --- | --- |
| `SYSTEM_ADMIN` | Vận hành toàn hệ thống; có toàn bộ permission |
| `ORG_OWNER` | Quản trị tổ chức và là role duy nhất ngoài system admin được chuyển quyền sở hữu |
| `ORG_MANAGER` | Quản lý tổ chức, thành viên, lớp học và nội dung nhưng không chuyển ownership |
| `TEACHER` | Quản lý lớp, nội dung, bài đánh giá và xem phân tích học viên |
| `REVIEWER` | Đọc và review nội dung/bài đánh giá; không author hoặc publish |
| `STUDENT` | Đọc nội dung, làm bài và xem tiến độ của chính mình |
| `PARENT` | Xem tiến độ của học sinh đã được liên kết |

Permission catalog, mapping mặc định của role và override theo account/workspace được lưu trong
PostgreSQL. API response trả permission hiệu lực theo từng workspace để frontend không tự suy diễn
ma trận quyền.

Bốn bảng nguồn:

- `identity.roles`: catalog role động, portal tương ứng và cờ role hệ thống.
- `identity.permissions`: catalog permission động.
- `identity.role_permissions`: permission mặc định của từng role.
- `identity.account_permission_overrides`: `GRANT` hoặc `DENY` theo account và workspace.

System admin quản trị tại ExamTwin Admin (`http://localhost:5177`) hoặc qua
`/api/v1/rbac/permissions`, `/api/v1/rbac/roles`, `/api/v1/rbac/roles/{roleCode}/permissions` và
`/api/v1/rbac/accounts/{accountId}/workspaces/{workspaceId}/overrides`. Không cho xóa
`SYSTEM_MANAGE` khỏi role `SYSTEM_ADMIN` để tránh khóa toàn bộ đường quản trị.

Các role chuẩn được seed bằng Flyway nhưng không còn được compile thành Java enum. Admin có thể tạo
role tùy chỉnh, chọn portal và gán permission. Membership và role-permission đều tham chiếu khóa ngoại
đến `identity.roles`; vì vậy không thể lưu một role không tồn tại.

## Enforcement

- Khi phát JWT, backend tính permission hiệu lực từ database. Claim `permissionsByWorkspace` giữ
  permission theo từng workspace; danh sách `permissions` phẳng chỉ phục vụ endpoint không có tenant
  và khả năng tương thích. `JwtAuthoritiesConverter` đọc claim đã được backend ký để tạo authority.
- Theo D24, `TenantAuthorization` truy vấn database ở mỗi request để kiểm tra membership ACTIVE
  và permission hiệu lực đúng workspace, gồm GRANT/DENY override. Đổi role, đình chỉ hoặc kích hoạt
  lại có hiệu lực ở API kế tiếp với token cũ. Claim membership chỉ dùng để chọn tenant.
- Backend bật method security và dùng `@PreAuthorize` tại application boundary.
- Frontend dùng `hasPortalAccess` và `hasPermission`; kiểm tra có thể nhận `workspaceId` để tránh
  dùng quyền của workspace A cho workspace B.
- Role/permission chỉ là action gate. Mọi API truy cập resource của tổ chức/lớp/học sinh vẫn phải
  kiểm tra resource thuộc đúng workspace và quan hệ parent-student tương ứng.
- Backend luôn là nguồn quyết định cuối cùng; route guard frontend chỉ phục vụ UX.
- Access token có TTL 15 phút. UI vẫn đọc claim và có thể cần refresh để cập nhật nút/route.
  Workspace vắng trong claim (mới được cấp, hoặc token được phát khi đang đình chỉ) cần refresh
  trước khi chọn tenant. Token có workspace từ trước đình chỉ dùng lại được ngay sau kích hoạt.

## Quản trị chương trình chuẩn (TM-160)

Chương trình chuẩn nằm trong workspace `PLATFORM` cố định `00000000-0000-4000-8000-000000000001`.
Người soạn và phát hành cần membership `SYSTEM_ADMIN` **trong workspace này**; quyền `CONTENT_PUBLISH`
ở workspace khác không đủ. Migration `V202611030001` đã cấp cho các system admin có lúc nâng cấp.
Admin mới được cấp thủ công bằng SQL (không có trigger đồng bộ), rồi đăng xuất và đăng nhập lại:

```sql
INSERT INTO identity.memberships (id, account_id, workspace_id, role, status)
SELECT gen_random_uuid(), id, '00000000-0000-4000-8000-000000000001', 'SYSTEM_ADMIN', 'ACTIVE'
FROM identity.accounts
WHERE email = 'admin@example.com'
ON CONFLICT (account_id, workspace_id, role) DO NOTHING;
```

Thu hồi bằng cách chuyển membership đó sang `SUSPENDED`; theo D24 quyền mất hiệu lực ở request kế
tiếp. Tài khoản hệ thống `…0002` dùng cho seed không đăng nhập được và không cần membership.

## Thêm permission mới

1. Tạo migration thêm permission vào `identity.permissions`.
2. Gán permission qua API quản trị hoặc seed `identity.role_permissions`.
3. Bảo vệ endpoint bằng `@PreAuthorize("hasAuthority('PERMISSION_<NAME>')")`.
4. Trả và kiểm tra permission theo workspace ở UI.
5. Thêm test cho cả trường hợp được phép và bị trả `403 ACCESS_DENIED`.

## Audit thay đổi quyền (TM-31)

`identity.access_control_changes` lưu audit cho `ROLE_CREATED`, `ROLE_UPDATED`,
`ROLE_PERMISSIONS_REPLACED` và `ACCOUNT_OVERRIDES_REPLACED`: người thực hiện, role hoặc
account/workspace đích, snapshot JSON cũ/mới và thời điểm UTC. Snapshot chỉ có tên, mô tả,
portal, permissions, grants và denies; không có trường password, token hoặc reason.

Mutation và audit nằm trong cùng transaction. Ghi audit thất bại sẽ rollback cả thay đổi;
validation thất bại không tạo bản ghi và HTTP 403 bị chặn trước service. Lưu cùng giá trị
(no-op) không tạo audit. Service cũng yêu cầu `SYSTEM_MANAGE`. Khóa role hoặc các membership
ACTIVE theo thứ tự id trước khi đọc snapshot cũ bảo đảm replacement đồng thời ghi đúng lịch sử.
Quy tắc chỉ `SYSTEM_ADMIN` được có `SYSTEM_MANAGE` áp dụng cả lúc tạo role.

Bản ghi chỉ được thêm: database trigger chặn UPDATE/DELETE, output port và API không có
thao tác sửa/xóa audit. Foreign key RESTRICT bảo vệ actor, target và workspace; quy trình
retention/erasure theo ADR-008 trong tương lai cần migration chuyên biệt để xử lý trigger
và dữ liệu tham chiếu trước khi xóa cứng.

System admin có `SYSTEM_MANAGE` tra cứu bằng `GET /rbac/audit-events` hoặc trang admin `/audit`.
Endpoint hỗ trợ `accountId`, `roleCode`, `limit` (1–100, mặc định 20) và cursor opaque, sắp xếp
`changedAt DESC, id DESC`; email và tên workspace được tra cứu hiện thời bằng batch lookup.
Trang admin lọc theo vai trò, hiển thị thời gian `Asia/Ho_Chi_Minh` và diff quyền chỉ đọc.
Bộ lọc account bằng tìm kiếm email trên UI được ghi nhận là cải tiến tiếp theo; hiện có thể
lọc account qua API bằng `accountId`, còn UI hiển thị lịch sử tổng hợp hoặc theo vai trò.
Email chỉ trả cho system admin. Quyền hệ thống vẫn lấy từ JWT theo D24 nên thay đổi quyền
admin có hiệu lực sau khi token cũ hết hạn (15 phút).

Membership role/status tiếp tục dùng lịch sử TM-34 trong `organization.membership_changes`,
được xem bằng `MEMBERSHIP_READ` trên teacher-web. TM-31 chặn UPDATE bảng này và giữ
ON DELETE CASCADE theo vòng đời membership. Audit xuyên hệ thống thuộc TM-112; không bổ sung
failed/denied event, correlation ID, lý do bắt buộc hoặc audit invitation/registration ở đây.

## Quản trị tenant và tài khoản (TM-109)

Các API `/admin/*` kiểm tra SYSTEM_ADMIN PLATFORM ACTIVE và quyền hiện hành ở mỗi request,
cùng guard tự khóa/admin cuối cùng và audit append-only. Xem [quản trị nền tảng](platform-administration.md)
để tích hợp API và hiểu giới hạn khóa tenant.

TM-41 class roles (OWNER, CO_TEACHER, ASSISTANT) are resource relationships, not workspace RBAC roles. Current workspace membership/permission and the class relationship must both authorize every request; see [classroom collaborators](classroom-enrollment.md#tm-41--classroom-collaborators).
