# Organization membership management

TM-34 quản lý membership tại teacher web `/members` cho organization workspace.

## Chính sách

| Actor | Membership được thay đổi | Role được gán |
| --- | --- | --- |
| ORG_MANAGER | TEACHER, REVIEWER | TEACHER, REVIEWER |
| ORG_OWNER | ORG_OWNER khác, ORG_MANAGER, TEACHER, REVIEWER | ORG_MANAGER, TEACHER, REVIEWER |

Mọi thay đổi cần permission MEMBERSHIP_MANAGE hiện hành. Không tự đổi membership, không gán
ORG_OWNER, không xóa hoặc chuyển ownership. STUDENT/PARENT/SYSTEM_ADMIN và role tùy chỉnh không
được quản lý ở đây. Mỗi người có thể có nhiều dòng membership; thay đổi chỉ áp dụng cho dòng đích.

Đổi role chỉ áp dụng cho ACTIVE và role khác hiện tại. Role đã có trong workspace, kể cả membership
đang đình chỉ, trả 409 MEMBER_ALREADY_EXISTS. Trạng thái chỉ chuyển ACTIVE → SUSPENDED hoặc
SUSPENDED → ACTIVE; chuyển khác trả 409 MEMBER_STATE_CONFLICT. Lý do bắt buộc 1–500 ký tự,
được bỏ khoảng trắng hai đầu. API không thu hồi refresh token hoặc session.

## Bảo vệ owner và tính đồng thời

Không đình chỉ/hạ quyền owner hoạt động cuối cùng (409 LAST_OWNER_REQUIRED). Transaction khóa tất
cả owner ACTIVE theo thứ tự ID trước membership đích và kiểm tra lại quyền sau khi chờ khóa.
Hai owner đình chỉ lẫn nhau đồng thời chỉ một lần thành công; actor còn lại mất quyền và nhận 403.

Do cấm tự đổi và yêu cầu actor là owner ACTIVE để thao tác owner khác, owner cuối cùng thường được
bảo vệ sớm bằng 403. Guard 409 là lớp bảo vệ bổ sung tại application boundary. Không thể đồng thời
có owner duy nhất và owner thứ hai đang hoạt động như ví dụ trong kế hoạch kiểm thử.

## API và lịch sử

API dùng prefix cấu hình (mặc định `/api/v1`), Bearer token và X-Tenant-Id:

- GET `/organizations/current/members` (MEMBERSHIP_READ).
- PUT `/organizations/current/members/{membershipId}/role`: `{role, reason}`.
- PUT `/organizations/current/members/{membershipId}/status`: `{status, reason}`.
- GET `/organizations/current/members/{membershipId}/history` (MEMBERSHIP_READ).

Lookup luôn giới hạn workspace; ID tổ chức khác trả 404 MEMBER_NOT_FOUND. Lịch sử mới nhất trước.
Migration `V202610270002__create_membership_changes.sql` tạo audit append-only trong organization,
lưu actor, tài khoản đích, workspace, role/status trước/sau, lý do và thời điểm UTC. Audit và mutation
cùng transaction. Không có API sửa/xóa audit hoặc domain event mới; cascade theo vòng đời account/workspace.

Theo D24, quyền API được kiểm tra từ database mỗi request. Claim chỉ chọn tenant. Workspace vắng
trong token (token phát khi đang đình chỉ hoặc trước khi được cấp workspace) cần refresh. Token có
workspace từ trước đình chỉ dùng lại ngay sau kích hoạt. UI có thể giữ quyền cũ đến lần refresh.
Xem [RBAC](role-based-access-control.md).

## UI và nghiệm thu thủ công

Danh sách hiển thị tên/email, role, trạng thái; dialog lý do bắt buộc, đình chỉ có màu cảnh báo.
Lịch sử hiển thị actor, trước/sau, lý do và giờ Asia/Ho_Chi_Minh. Action tự đổi hoặc vượt ma trận bị ẩn;
backend vẫn quyết định cuối cùng. Bao gồm loading, empty, error và chế độ chỉ xem.

1. Đăng nhập owner, chọn organization và mở `/members` trên desktop và màn hình hẹp.
2. Chụp danh sách, dialog đổi role, cảnh báo đình chỉ và lịch sử sau thay đổi.
3. Giữ phiên thành viên ở trình duyệt khác; nâng/hạ role, đình chỉ/kích hoạt và gọi API cùng token.
4. Thử manager, tài khoản chỉ xem và membership của tổ chức khác.

Các bước trên dùng để capture UI khi human review local.

TM-31 bổ sung trigger từ chối UPDATE trên `organization.membership_changes`; giữ nguyên ON DELETE CASCADE của TM-34.
