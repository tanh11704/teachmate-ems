# Organization member invitations

TM-33 cung cấp luồng mời thành viên vào organization workspace bằng email, link hoặc mã dùng một lần.

## Chính sách

- `ORG_MANAGER` được mời `TEACHER` và `REVIEWER`.
- `ORG_OWNER` được mời thêm `ORG_MANAGER`.
- Lời mời gắn với email; tài khoản nhận lời phải đăng nhập bằng đúng email đó.
- Link token và code hết hạn sau 7 ngày, chỉ dùng một lần. Database chỉ lưu SHA-256 hash.
- Mời lại cùng email và role sẽ thu hồi lời mời pending cũ.
- Accept thành công tạo hoặc kích hoạt membership và phát domain event `membership.created` qua outbox.

## API và UI

Quản lý dùng `/api/v1/organizations/current/invitations` với `X-Tenant-Id` và permission `MEMBERSHIP_READ`/`MEMBERSHIP_MANAGE`. Người nhận dùng `/api/v1/invitations/accept` sau khi đăng nhập.

Teacher web có trang `/members` để tạo, xem và thu hồi lời mời. Auth web có trang `/invitations/accept`; link email tự điền token, còn người dùng có thể nhập code thủ công.

## SMTP

Local mặc định đặt `INVITATION_MAIL_ENABLED=false`; API vẫn trả link và code một lần để kiểm thử. Khi triển khai, cấu hình:

```dotenv
INVITATION_MAIL_ENABLED=true
INVITATION_MAIL_FROM=no-reply@your-domain.example
INVITATION_ACCEPT_BASE_URL=https://auth.your-domain.example/invitations/accept
SMTP_HOST=smtp.provider.example
SMTP_PORT=587
SMTP_USERNAME=your-smtp-user
SMTP_PASSWORD=your-smtp-password
SMTP_AUTH=true
SMTP_STARTTLS=true
SMTP_STARTTLS_REQUIRED=true
```

Không commit credential SMTP. Lưu chúng trong GitHub Environment Secrets và file `.env` chỉ tồn tại trên VPS.
