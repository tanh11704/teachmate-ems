# Liên kết phụ huynh – học sinh (TM-35)

Học sinh mời trong `/guardians`; ORG_OWNER/ORG_MANAGER mời học sinh đang ghi danh trong lớp của organization từ roster. Phụ huynh đăng nhập bằng email nhận lời mời và xác nhận tại `/guardian-links/accept`. Trang chủ parent-web chỉ liệt kê học sinh đang được liên kết, không cung cấp dashboard điểm (TM-102).

## Xác thực qua hộp thư

Theo quyết định của người yêu cầu ngày 29/10/2026, **mã và link chỉ gửi tới email phụ huynh qua SMTP**, không trả cho học sinh/nhà trường, không ghi log hoặc event. Luồng đăng ký mới đã xác minh email theo TM-170; một số tài khoản legacy vẫn chưa xác minh. TM-35 tiếp tục yêu cầu mã riêng gửi tới hộp thư cho từng liên kết theo quyết định đã chốt. `IssuedGuardianInvitation` chỉ chứa `invitation` và `emailDelivered: true`; không có `code` hoặc `acceptUrl`. SMTP tắt hoặc gửi lỗi trả `503 GUARDIAN_MAIL_UNAVAILABLE` và rollback lời mời cùng việc thu hồi pending cũ. Không có đường bỏ qua SMTP trong production. Email không được tự coi là bằng chứng pháp lý về quan hệ người giám hộ.

Phụ huynh phải giữ bí mật email/mã, chỉ xác nhận nếu là con mình. Token trong URL được đọc vào memory rồi xóa khỏi thanh địa chỉ bằng `history.replaceState`; không tự gọi URL do người dùng dán. Không lưu token/mã trong localStorage hoặc sessionStorage. Nếu chưa đăng nhập, đăng nhập rồi mở lại email hoặc nhập mã. Đây là điều chỉnh có chủ đích so với kế hoạch giữ token qua callback để tuân thủ quy tắc không lưu bí mật trong browser storage.

## API

Tất cả đường dẫn có prefix `/api/v1`, Bearer token và `X-Tenant-Id` của membership hiện hành. Header không cho phép đọc tài nguyên của workspace khác.

| Method | Path | Quyền và phạm vi |
| --- | --- | --- |
| POST | `/guardian-links/student/invitations` | STUDENT + GUARDIAN_LINK_REQUEST; student lấy từ principal |
| GET | `/guardian-links/student` | Lời mời và lịch sử quan hệ của chính học sinh |
| DELETE | `/guardian-links/student/invitations/{invitationId}` | Thu hồi pending của chính học sinh |
| POST | `/guardian-links/school/invitations` | ORG_OWNER/ORG_MANAGER + GUARDIAN_LINK_SCHOOL_INVITE trong ORGANIZATION; classroomId/enrollmentId phải đang học |
| GET | `/guardian-links/school/invitations` | Lời mời nguồn từ organization hiện hành |
| DELETE | `/guardian-links/school/invitations/{invitationId}` | Thu hồi pending trong organization hiện hành |
| POST | `/guardian-links/accept` | PARENT + CHILD_PROGRESS_READ; mã hoặc token nhận qua email |
| GET | `/guardian-links/children` | Chỉ con ACTIVE và tài khoản học sinh ACTIVE |
| GET | `/guardian-links/children/{studentId}` | Kiểm tra quan hệ hiện hành, không có quyền → 404 |
| GET | `/guardian-links/parent/history` | Lịch sử của chính phụ huynh |
| POST | `/guardian-links/{linkId}/revoke` | Một trong hai bên, đúng role/permission hiện hành; người ngoài → 404 |

Tạo lời mời và accept yêu cầu `Idempotency-Key`. Receipt được scope theo actor, workspace, operation và key; payload khác dùng cùng key → `409 IDEMPOTENCY_KEY_REUSED`. Receipt không chứa secret dạng rõ. Accept replay vẫn yêu cầu quan hệ đang active và học sinh ACTIVE; không dùng receipt để bỏ qua thu hồi quyền. Revoke không yêu cầu idempotency key: lần lặp trả `409 GUARDIAN_LINK_STATE_CONFLICT`, không tạo thêm lịch sử.

Validation trả 422 với JSON Pointer `/parentEmail`, `/secret`, `/reason`; reason không bắt buộc, tối đa 500 ký tự. Sai cú pháp/UUID/header → 400. Secret không tồn tại → 404; hết hạn → 410; đã nhận/thu hồi → 409; email không khớp → 403. Không trả tên học sinh qua lỗi đoán ID. `/guardian-links/accept` chịu general API rate limit theo JWT subject, không có miễn trừ riêng.

## Trạng thái, giao dịch và lịch sử

Lời mời: `PENDING`, `ACCEPTED`, `REVOKED`; `EXPIRED` được suy ra khi PENDING và `expiresAt <= now`. TTL mặc định 7 ngày. Mời lại cùng học sinh/email thu hồi pending cũ. Tạo lời mời, accept và revoke serialize theo học sinh bằng transaction-scoped PostgreSQL advisory lock trong schema guardian; accept thêm pessimistic lock trên lời mời. Link/code hash SHA-256 duy nhất; bảng không lưu secret dạng rõ. Chèn link ACTIVE dùng partial unique index và `ON CONFLICT DO NOTHING` để tránh transaction bị hỏng do cạnh tranh.

Quan hệ: `ACTIVE` hoặc `REVOKED`. Chỉ parent/student của quan hệ được hủy. Lưu thời điểm, actor, role suy từ bên hủy và reason; bản ghi đã REVOKED không được chuyển lại ACTIVE. Mời lại và chấp thuận tạo link row mới, giữ lịch sử cũ. School không được hủy link ACTIVE. Link không tạo organization membership, không thay đổi classroom join/consent.

SMTP là external side effect trong transaction: mail có thể được phát nhưng transaction sau đó thất bại, khiến mã không dùng được; người gửi có thể thử lại. Không có durable notification/outbox trong phạm vi này. Không phát event mới.

## Cấu hình

- `GUARDIAN_LINK_TTL=P7D`
- `GUARDIAN_LINK_ACCEPT_BASE_URL=http://localhost:5175/guardian-links/accept` (production dùng HTTPS)
- `INVITATION_MAIL_ENABLED=true`, `INVITATION_MAIL_FROM` và `SMTP_*` dùng chung cấu hình mail hiện có.

Migration mới `V202610290002__create_guardian_links.sql` tạo schema guardian, link_invitations, links, request_receipts và hai permission. STUDENT được mời, ORG_OWNER/ORG_MANAGER được school invite; SYSTEM_ADMIN được cấp hai permission tường minh nhưng service vẫn yêu cầu role nghiệp vụ phù hợp. PARENT dùng CHILD_PROGRESS_READ hiện có. Không đổi migration đã áp dụng.

## Hợp đồng cho TM-102 / TM-168

`GuardianAccessUseCase.canReadStudent(TenantContext parentTenant, UUID studentId)` là public application port. Mỗi request đọc dữ liệu con, kể cả điểm, phải gọi gate này: tài khoản parent ACTIVE, PARENT membership active, CHILD_PROGRESS_READ hiện hành, link ACTIVE, tài khoản student ACTIVE. Không cache quyền trong JWT hoặc lấy workspace lớp làm quyền đại diện phụ huynh. Gate trả false khi thiếu bất kỳ điều kiện nào; API dữ liệu con phải che resource bằng 404. Backend hiện chưa có API điểm; test chứng minh gate và child lookup, không tuyên bố đã tích hợp module điểm.

Không gọi identity/classroom out-port nội bộ: guardian dùng AccountLookupUseCase và StudentEnrollmentUseCase.currentStudentOfEnrollment (query có workspace predicate, lớp/enrollment ACTIVE và open period).

## Tích hợp develop và API version

API version là `0.21.0`, kế tiếp `0.20.1` trên develop. Migration guardian dùng version `202610290002`, sau migration email verification `202610290001` và tránh trùng `202610280001` đã được assessment dùng. Test fixture đăng ký qua `TestAccounts.registerVerified`, hoàn tất cả bước xác minh email mới; không bỏ qua xác minh hay lấy session trực tiếp từ register.

## Đồng bộ clock cho ghi danh

Full gate TM-35 phát hiện clock PostgreSQL trong VM có thể đi trước Java vài mili giây. Trước đây ghi danh mới lấy `joinedAt` từ default DB, trong khi withdraw/restore dùng application `Clock`, dẫn tới `endedAt < startedAt` và lỗi 500 khi rời lớp ngay sau join. Adapter tạo ghi danh nay dùng cùng `Clock` của lifecycle, cắt về microsecond; DB default và dữ liệu lịch sử giữ nguyên. Không đổi constraint, quyền hoặc policy lớp. Có regression test với fixed clock và các integration test lifecycle hiện có.

## Kiểm chứng và giới hạn

Integration tests dùng Testcontainers PostgreSQL và mailbox test double chỉ giữ secret trong memory; bao phủ code/token, SMTP failure rollback, hết hạn, sai email, supersede, IDOR, tenant/role, suspension, inactive student, revoke/relink, idempotency và concurrency. Cần kiểm chứng SMTP thực với hộp thư thử trước khi triển khai.

Chụp UI tại 360×800 và 1280×800: parent `/` rỗng/có con, `/guardian-links/accept` idle/pending/410; student `/guardians` đã gửi/lịch sử; teacher roster → Mời phụ huynh. Với SMTP bật, mã lấy từ hộp thư phụ huynh, không từ UI học sinh/nhà trường. Screenshot chỉ dùng dữ liệu test, đặt dưới `.ui-evidence/`, không commit.

Teacher-web có dialog tạo school invite; list/revoke school invitations có API, chưa có UI riêng (phần tùy chọn của kế hoạch). Phối hợp route/onboarding với TM-171 trước khi mở PR. D21 vẫn Đề xuất; các lựa chọn mặc định về quyền học sinh khởi tạo/hủy, TTL 7 ngày và không có outbox chưa phải PO/Legal sign-off.
