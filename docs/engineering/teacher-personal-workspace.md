# Teacher personal workspace onboarding

Giáo viên mới có thể đi từ đăng ký đến lớp học đầu tiên mà không cần tạo tổ chức, chọn gói dịch vụ
hoặc cấu hình thanh toán.

Chỉ intent TEACHING mới tạo workspace PERSONAL (TM-171).

## Luồng nghiệp vụ

1. Người dùng đăng ký với onboarding intent `TEACHING`.
2. Identity tạo atomically account, workspace loại `PERSONAL` và membership `TEACHER` đang hoạt động.
3. Session trả về workspace cùng các permission mặc định, bao gồm `CLASSROOM_READ` và
   `CLASSROOM_MANAGE`.
4. Teacher web chọn membership giáo viên, tải danh sách lớp của workspace và hiển thị empty state.
5. Giáo viên nhập tên lớp, môn học và tùy chọn khối/trình độ để tạo lớp đầu tiên.
6. Backend kiểm tra account có membership `TEACHER` hoạt động đúng workspace trước khi tạo lớp và
   sinh mã tham gia tám ký tự.

## API

- `GET /api/v1/classrooms`: xem lớp trong tenant được chọn bằng header `X-Tenant-Id`.
- `POST /api/v1/classrooms`: tạo lớp trong personal hoặc organization workspace đang hoạt động.

Frontend route guard chỉ phục vụ trải nghiệm. Backend luôn kiểm tra permission JWT và membership
theo `accountId + tenantId`, vì vậy không thể đổi tenant để tạo hoặc đọc lớp của giáo viên
khác.

## Dữ liệu

`classroom.classrooms` lưu workspace sở hữu, người tạo, tên, môn học, khối/trình độ, trạng thái và mã
tham gia duy nhất. Xóa workspace sẽ xóa các lớp thuộc workspace; xóa account không tự động xóa lớp để
không làm mất dữ liệu đã thuộc workspace.

Task này không triển khai membership học sinh theo mã tham gia. Join code được tạo sẵn làm contract
cho vertical slice onboarding học sinh sau này.
