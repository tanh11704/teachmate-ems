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
- Tenant-owned controller dùng `TenantAuthorization` để kiểm tra permission đúng workspace trước khi
  gọi application service. Không dùng authority phẳng làm quyết định cuối cùng cho tenant API.
- Backend bật method security và dùng `@PreAuthorize` tại application boundary.
- Frontend dùng `hasPortalAccess` và `hasPermission`; kiểm tra có thể nhận `workspaceId` để tránh
  dùng quyền của workspace A cho workspace B.
- Role/permission chỉ là action gate. Mọi API truy cập resource của tổ chức/lớp/học sinh vẫn phải
  kiểm tra resource thuộc đúng workspace và quan hệ parent-student tương ứng.
- Backend luôn là nguồn quyết định cuối cùng; route guard frontend chỉ phục vụ UX.
- Access token có TTL 15 phút. Sau khi admin thay đổi quyền, frontend tự dùng refresh token để lấy
  access token mới; permission mới được áp dụng chậm nhất ở lần refresh kế tiếp.

## Thêm permission mới

1. Tạo migration thêm permission vào `identity.permissions`.
2. Gán permission qua API quản trị hoặc seed `identity.role_permissions`.
3. Bảo vệ endpoint bằng `@PreAuthorize("hasAuthority('PERMISSION_<NAME>')")`.
4. Trả và kiểm tra permission theo workspace ở UI.
5. Thêm test cho cả trường hợp được phép và bị trả `403 ACCESS_DENIED`.
