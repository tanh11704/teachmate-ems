# Xác minh email khi đăng ký (TM-170)

Đăng ký mật khẩu trả `202`, `data.nextStep = VERIFY_EMAIL`, không có session hay
`Set-Cookie`. Email mới tạo account `PENDING_VERIFICATION` không có mật khẩu,
workspace hoặc membership. Người dùng chưa thể đăng nhập hay tạo lớp.

Mỗi lần đăng ký được phép gửi thư có một verification attempt riêng: hash SHA-256
của token ngẫu nhiên 256 bit, bcrypt của mật khẩu và onboarding intent. Xác minh
đòi hỏi cả link và mật khẩu của đúng lần đăng ký; mở link của người đăng ký trước
không đủ để kích hoạt mật khẩu của họ. Thành công kích hoạt account, tạo workspace
cá nhân và session; mọi link khác của account bị vô hiệu. Mật khẩu sai không tiêu
thụ link. Link hết hạn hoặc dùng lại trả `422 INVALID_EMAIL_VERIFICATION`.

Đăng ký email ACTIVE có cùng phản hồi 202; chủ email nhận thông báo đăng ký.
Đăng ký lại email PENDING tạo attempt riêng khi hết cooldown. Tài khoản bị đình
chỉ/vô hiệu không được kích hoạt. Resend luôn trả cùng 202 cho email hợp lệ, dù
không tồn tại hoặc bị giới hạn. Email sai định dạng trả 422 validation.

## Chính sách đã chốt

- Link có hiệu lực 24 giờ.
- Gửi lại cách nhau ít nhất 60 giây, tối đa 5 email xác minh/account trong 24 giờ.
- Thông báo đăng ký có cùng giới hạn nhưng đếm riêng theo loại thư.
- Confirm và resend dùng chung bucket credential theo IP với login/register/Google.
- Workspace/membership chỉ được tạo sau xác minh hoặc đăng nhập Google hợp lệ.

## Google và tài khoản cũ

Google có email verified tiếp quản account PENDING: không giữ mật khẩu cũ,
thu hồi mọi refresh-token family và verification attempt, cấp workspace theo
intent trong yêu cầu Google. Validator của access token kiểm tra session family
nên việc thu hồi có hiệu lực cả với JWT chưa hết hạn.

**Quyết định của người phụ trách thay thế kế hoạch ban đầu cho legacy:** account
ACTIVE có mật khẩu nhưng chưa có `email_verified_at` phải xác minh trước khi
liên kết Google. API Google trả `422 EMAIL_VERIFICATION_REQUIRED`. Vào
`/verify-email`, yêu cầu gửi link rồi xác minh bằng mật khẩu hiện có. Resend tạo
attempt dùng bcrypt hiện tại, `intent = NULL` vì không cần provisioning. Confirm
không tạo lại workspace/membership, giữ mật khẩu, đánh dấu verified và thu hồi
session cũ trước khi cấp session mới. Sau đó liên kết Google giữ mật khẩu; cả
hai cách đăng nhập tiếp tục dùng được. Đăng nhập mật khẩu legacy hiện tại vẫn
được giữ trong giai đoạn chuyển đổi; yêu cầu xác minh áp dụng trước liên kết Google.

Migration mới `V202610290001__email_verification.sql` thêm cột xác minh và hai
bảng `identity.email_verifications`, `identity.account_mail_dispatches`. Google
account cũ được backfill `email_verified_at = created_at`; password-only account
không được tự coi là verified.

### Rủi ro còn lại của tài khoản legacy

Nếu kẻ tấn công đã đăng ký email nạn nhân trước TM-170, mật khẩu legacy có thể
thuộc về kẻ tấn công. Chủ email không biết mật khẩu đó nên không thể hoàn tất
xác minh; Google sẽ tiếp tục trả `EMAIL_VERIFICATION_REQUIRED`. Trong khi đó,
kẻ tấn công vẫn có thể đăng nhập bằng mật khẩu vì chính sách hiện tại giữ luồng
đăng nhập mật khẩu legacy. Do đó mục tiêu loại bỏ quyền truy cập của người đăng
ký trước trong AC3 chưa được bảo đảm cho nhóm legacy này. Đây là giới hạn đã
biết của quyết định yêu cầu legacy xác minh bằng mật khẩu hiện tại, không áp dụng
cho đăng ký mới PENDING.

Cần việc nối tiếp do Product/Security chốt: đường khôi phục qua hỗ trợ/admin có
kiểm chứng chủ email, hoặc cơ chế takeover legacy sau khi có luồng quên mật khẩu.
Chưa có issue nối tiếp được tạo trong lần bàn giao local này; người phụ trách cần
tạo và liên kết nó khi chuẩn bị PR. Không tự thay đổi chính sách legacy trong TM-170.

## Đồng thời và gửi mail

Application transaction lấy PostgreSQL transaction advisory lock theo email đã
chuẩn hóa trước các thay đổi register/resend/confirm/Google. Khóa bao gồm email
chưa có account, tránh unique-email race làm transaction rollback-only và tránh
vượt throttle hay provisioning hai lần. Confirm lấy khóa email trước khóa row
verification và đọc lại trạng thái sau khi có khóa.

Mail được gửi sau commit trên executor riêng có hàng đợi giới hạn. Listener `@EventListener` đồng bộ đăng ký callback transaction sau commit; không dùng
`@TransactionalEventListener` vì Spring Modulith tự ghi payload vào event publication,
bao gồm raw token. Kiểm thử kiểm tra token không xuất hiện trong cả publication và
archive. Đây là thay đổi so với adapter mail trong kế hoạch để bảo vệ bí mật. Các request
mail nội bộ chỉ tồn tại trong bộ nhớ, không phải integration event/outbox; raw
link không được lưu DB hoặc log. Đây là cơ chế best-effort theo kế hoạch của story:
process chết sau commit, SMTP lỗi hoặc queue đầy có thể làm mất thư; người dùng
có thể gửi lại sau cooldown. Reservation gửi thư vẫn tính vào giới hạn. Cần cơ
chế giao thư bền vững riêng nếu sau này yêu cầu retry tự động.

## Cấu hình và vận hành

Dùng SMTP hiện có (`spring.mail.*` / `SMTP_*`), không thêm dịch vụ Compose trong
TM-170. Production cần cấu hình SMTP và sender hợp lệ trước khi bật đăng ký.
Local có thể dùng SMTP thử nghiệm hoặc mail catcher do người phát triển cung cấp.
Không log link để thay thế SMTP. Mail mặc định tắt: không thể hoàn tất đăng ký
mật khẩu nếu chưa cấu hình kênh nhận thư.

| Biến | Mặc định |
| --- | --- |
| `AUTH_EMAIL_VERIFICATION_TTL` | `PT24H` |
| `AUTH_EMAIL_RESEND_COOLDOWN` | `PT60S` |
| `AUTH_EMAIL_MAX_PER_DAY` | `5` |
| `AUTH_EMAIL_VERIFICATION_BASE_URL` | `http://localhost:5176/verify-email` |
| `AUTH_LOGIN_URL` | `http://localhost:5176/login` |
| `AUTH_MAIL_ENABLED` | fallback `INVITATION_MAIL_ENABLED`, rồi `false` |
| `MAIL_HEALTH_ENABLED` | fallback `AUTH_MAIL_ENABLED`, rồi `INVITATION_MAIL_ENABLED`, rồi `false` |
| `AUTH_MAIL_FROM` | fallback `INVITATION_MAIL_FROM`, rồi `no-reply@examtwin.vn` |

Cấu hình base URL HTTPS của auth-web trên môi trường triển khai, không trỏ production
vào localhost. `MAIL_HEALTH_ENABLED` cho phép cấu hình health check độc lập;
nếu không đặt, nó dùng `AUTH_MAIL_ENABLED`, rồi fallback `INVITATION_MAIL_ENABLED`.
Khi đặt rõ `AUTH_MAIL_ENABLED=false` nhưng dùng invitation SMTP, đặt
`MAIL_HEALTH_ENABLED=true` để health check vẫn hoạt động.

## Contract và kiểm thử thủ công

OpenAPI giữ các response 201/409 cũ để tương thích baseline; implementation register
chỉ trả 202 cho request hợp lệ. Client phải chuyển sang register → kiểm tra hộp thư
→ confirm; session chỉ xuất hiện sau confirm hoặc Google.

1. Trên `/register`, chọn intent và gửi email mới: kiểm tra panel hộp thư, countdown
   60 giây và không chuyển sang portal.
2. Mở thư ở mail catcher: URL chứa token; `/verify-email` xóa token khỏi URL sau
   khi đọc, yêu cầu mật khẩu và có nút hiện/ẩn.
3. Xác minh thành công: chuyển đến lời mời đang chờ hoặc `/choose-portal`.
4. Thử mật khẩu sai, link hết hạn và link đã dùng: có thông báo an toàn và form
   gửi lại; thử email không tồn tại nhận cùng phản hồi.
5. Kiểm tra Google tiếp quản pending và legacy yêu cầu xác minh trước; chạy test
   đồng thời để kiểm tra không tạo workspace hai lần.

Dùng dữ liệu giả khi chụp UI; không đưa token, mật khẩu hoặc email thật vào ảnh.
Pending account và lịch sử dispatch hiện chưa có job dọn dẹp; retention là việc
nối tiếp. Đổi/quên mật khẩu nằm ngoài phạm vi story.
