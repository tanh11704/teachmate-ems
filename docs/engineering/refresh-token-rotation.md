# Refresh token rotation

ExamTwin dùng access token JWT ngắn hạn và refresh token opaque để duy trì phiên đăng nhập mà không
lưu credential dài hạn trong JavaScript.

## Luồng phiên đăng nhập

1. Đăng ký, đăng nhập, Google Sign-In hoặc đổi authorization code trả access token trong JSON.
2. Backend sinh refresh token ngẫu nhiên 256 bit và gửi qua cookie `HttpOnly`.
3. Frontend giữ access token trong `sessionStorage` và gọi `POST /api/v1/auth/refresh` trước khi JWT
   hết hạn.
4. Mỗi lần refresh, backend vô hiệu token cũ, sinh token thay thế trong cùng một family và cập nhật
   cookie.
5. `POST /api/v1/auth/logout` thu hồi toàn bộ family hiện tại và xóa cookie.

## Mô hình an toàn

- PostgreSQL chỉ lưu SHA-256 của refresh token; raw token không được ghi log hoặc trả trong JSON.
- Cookie có `HttpOnly`, `SameSite=Strict`, path `/api/v1/auth` và mặc định có `Secure`.
- Khi một token đã rotate bị dùng lại, toàn bộ family bị revoke để giới hạn thiệt hại do token bị
  đánh cắp.
- Refresh token mặc định sống 30 ngày nhưng không được gia hạn vượt khỏi chính sách cấu hình của
  từng token mới.
- Access token vẫn là nguồn xác thực API; refresh endpoint chỉ dùng cookie và không chấp nhận bearer
  token thay thế.

## Cấu hình

| Biến | Mặc định | Ý nghĩa |
| --- | --- | --- |
| `AUTH_REFRESH_TOKEN_TTL` | `P30D` | TTL theo định dạng ISO-8601 Duration |
| `AUTH_REFRESH_COOKIE_NAME` | `teachmate_refresh` | Tên cookie |
| `AUTH_REFRESH_COOKIE_SECURE` | `true` | Chỉ gửi cookie qua HTTPS |
| `AUTH_REFRESH_COOKIE_SAME_SITE` | `Strict` | Chính sách SameSite |

Môi trường local dùng HTTP phải đặt `AUTH_REFRESH_COOKIE_SECURE=false`. Production phải giữ `true`,
dùng HTTPS và chỉ cho phép các origin cụ thể qua CORS.

## Vận hành

Bảng `identity.refresh_tokens` hỗ trợ rotation, reuse detection và revoke theo family. Không truy vấn
hay hiển thị `token_hash` trong giao diện quản trị. Sau này có thể bổ sung màn hình quản lý thiết bị
bằng metadata riêng (thiết bị, IP đã rút gọn, lần dùng cuối) mà không làm lộ token.
