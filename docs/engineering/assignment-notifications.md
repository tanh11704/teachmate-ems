# Thông báo giao bài (TM-103, giai đoạn 1)

Quyết định người yêu cầu cho phép triển khai theo giai đoạn: chỉ nhận `assessment.assigned` v1 thật từ TM-59; giữ nguyên AC1–AC3. Kết quả/công bố điểm, cảnh báo rủi ro, báo cáo và link mở bài vẫn chờ module đích. Tài liệu này không phải waiver AC hoặc xác nhận Jira Done.

## Luồng và quyền

Kafka group `assignment-notification-v1` đọc transactional outbox qua topic domain hiện có. `AssignmentNotificationSource` kiểm tra quyền đọc assignment hiện hành của actor phát event, tenant, assessment và actor khớp bản giao bài; chỉ trả snapshot recipient bất biến, không tra lại nhóm hiện tại. Thu hồi quyền actor trước lúc consume khiến event chờ xử lý; không bỏ qua event. Vận hành cần theo dõi lag và khôi phục quyền hợp lệ/đối soát với người phụ trách, không giả mạo actor.

Một transaction tạo toàn bộ inbox và trạng thái email. Unique `(workspace_id, event_id, recipient_id)` chống phát lại/concurrent consume; replay không đổi đã đọc, consent hoặc trạng thái email. Consumer retry vô hạn khi lỗi, không commit offset trước khi ghi bền vững; sự kiện hỏng sẽ giữ partition để điều tra. Không ghi raw payload/SMTP exception vào log nghiệp vụ.

Inbox thuộc **tài khoản**, tương tự lời mời lớp: học sinh đăng nhập bằng workspace cá nhân, còn source workspace thuộc giáo viên. Không cấp học sinh membership workspace giáo viên. Mọi inbox query dùng recipient từ JWT qua TenantContext; không nhận recipient từ client. API kiểm tra lại account active, membership STUDENT và OWN_PROGRESS_READ; HTTP cũng kiểm tra permission. Danh sách chỉ chứa template cố định và trạng thái của chính người nhận. Detail/đánh dấu đã đọc kiểm tra thêm AssignmentEligibility và workspace nguồn; rời lớp, lớp lưu trữ hoặc sai tenant nguồn trả 404. Inbox không tiết lộ tên lớp, tên người khác, nội dung bài, điểm hoặc đáp án.

Student-web `/notifications` và `/notifications/{id}` là trang thật; email chỉ trỏ trang chi tiết này, không trỏ route làm bài chưa có. Khi cần đăng nhập, chỉ lưu đường dẫn notification UUID nội bộ vào sessionStorage để quay lại sau central sign-in; không lưu token/credential và không nhận URL chuyển hướng bên ngoài. Không sửa teacher/parent portal vì giai đoạn này chỉ thông báo học sinh trong snapshot TM-59.

## API và lưu trữ

OpenAPI 0.50.0 bổ sung GET `/notifications`, GET `/notifications/{id}`, PUT `/notifications/{id}/read`, GET/PUT `/notifications/email-preference`. Pagination page/size (20, tối đa 100); read idempotent. API thành công theo envelope chung, lỗi problem+json tiếng Việt và correlationId. Preferences hiện chỉ điều khiển email bài giao; không thay thế toàn bộ TM-104.

Migration mới `V202611270002__assignment_notifications.sql` tạo schema notification, notices và assignment_email_preferences; index inbox, pending email, unique event/người nhận trong workspace. Không có FK xuyên context. Không lưu địa chỉ email hoặc payload sự kiện thô. Không thay migration cũ.

## Email và vận hành an toàn

In-app luôn bật. Email opt-in mặc định false; chỉ bài giao sau khi opt-in được xếp PENDING. Tắt email hủy các pending còn chờ (SKIPPED); worker cũng kiểm tra consent trước gửi. Không gửi lại các thông báo SKIPPED khi bật email về sau. Worker tra email verified/active qua public identity port và kiểm tra lại eligibility nguồn; chưa xác minh hoặc đã mất quyền thì SKIPPED.

`NOTIFICATION_MAIL_ENABLED=false` mặc định, tách khỏi mail đăng ký/mời. Không bật SMTP thật khi phát triển. `NOTIFICATION_STUDENT_URL` là origin/base URL tin cậy của student-web; production dùng HTTPS. `NOTIFICATION_MAIL_FROM` mặc định no-reply@example.invalid, cần cấu hình địa chỉ gửi hợp lệ khi vận hành.

Worker độc lập transaction giao bài/chấm điểm; batch mặc định 20, mỗi 10 giây, tối đa 5 lần, backoff 30/60/120/240… giây (cap 1 giờ). Các tham số kỹ thuật cấu hình bằng `NOTIFICATION_MAIL_BATCH_SIZE`, `NOTIFICATION_MAIL_MAX_ATTEMPTS`, `NOTIFICATION_MAIL_DELAY`. Row lock SKIP LOCKED tránh hai worker gửi cùng hàng đang xử lý. Trạng thái SKIPPED/PENDING/SENT/FAILED và attempts hiển thị cho người nhận. FAILED giữ nguyên để đối soát, không có API retry thủ công trong giai đoạn này. Giới hạn SMTP timeout nên cấu hình ở Spring mail trước khi vận hành.

SMTP không hỗ trợ exactly-once: nếu SMTP đã nhận nhưng ứng dụng chết trước commit trạng thái, lần chạy sau có thể gửi lại. Unique event/người nhận đảm bảo một inbox/job, không hứa exactly-once ở nhà cung cấp mail. Không lưu/log exception SMTP vì có thể chứa địa chỉ hoặc credential. Email plain text chỉ template cố định và URL notification UUID, không có tên người, lớp, điểm hay đáp án.

## Kiểm tra và bàn giao

Test tập trung: snapshot/permission nguồn; account ownership, membership revoked, eligibility nguồn; opt-in mặc định off/opt-out; SMTP lỗi, terminal failure; mail template; SQL dedup concurrent consume và SKIP LOCKED (Testcontainers); UI loading/empty/error/permission, pending click và kết quả thao tác. Không dựng producer nghiệp vụ giả để nghiệm thu.

Regression correlation ID: `MockMvcBuilders.webAppContextSetup(...).apply(springSecurity())` không tự cài các servlet `FilterRegistrationBean`. `NotificationApiTests` phải gắn filter từ bean `correlationIdFilter` trước security, tương ứng thứ tự chạy thật. Không thay bằng request attribute giả hoặc bỏ assertion của error contract. Test kiểm tra correlation ID trong header/body của lỗi validation, JSON sai định dạng, quyền và ownership; header không an toàn được thay bằng UUID, không phản chiếu nội dung request nhạy cảm. Các test database/API ép `teachmate.notification.mail.enabled=false` để không gửi email thật.

Automation kiểm tra UI từ `apps/student-web/dist` với fixtures khai báo trong `ui_captures` của báo cáo: inbox empty/filled/error/permission-denied và detail unread/read/error/permission-denied. Chỉ đặt session hint không bí mật trong localStorage; phiên đăng nhập được trả qua mock POST `/api/v1/auth/refresh`, không lưu credential trong browser storage. Automation chụp ở 360/1280 và focus nút chính; reviewer có thể kiểm tra thêm 768/1440. Không gửi request backend hoặc email thật trong capture.

Ảnh header `/images/notifications/inbox.webp` là artwork người dùng cung cấp, đã được chuyển thành WebP 1536×1024, tỷ lệ 3:2 (khoảng 17 KB). Asset map tại `assets.ts` ghi đúng kích thước ảnh; ảnh trang trí dùng alt rỗng. Fallback SVG theo design tokens vẫn được giữ khi ảnh không tải được. Đây là artwork trong repository, không phải ảnh web hay UI screenshot.

Các tích hợp ngoài giai đoạn này vẫn chưa nghiệm thu. Human thực hiện cập nhật develop, CI đầy đủ, review/commit/PR và chuyển trạng thái Jira.
