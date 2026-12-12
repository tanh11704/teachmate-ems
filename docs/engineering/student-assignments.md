# Bài được giao cho học sinh (TM-60)

## API

Hai endpoint yêu cầu Bearer token và header `X-Tenant-Id`. Prefix mặc định là `/api/v1`.

- `GET /student-assignments?status=OPEN&page=0&size=20` trả `items`, `page`, `size`, `totalItems`, `totalPages` và `hasNext` trong `data`. `page` bắt đầu từ 0 và `size` từ 1 đến 100. Danh sách trống có `items: []`, `totalItems: 0`, `totalPages: 0`, `hasNext: false`. Nếu trang vượt khỏi kết quả, `items` rỗng và các trường tổng vẫn phản ánh toàn bộ kết quả phù hợp.
- `GET /student-assignments/{assignmentId}` trả metadata của bài đã giao. Lỗi 404 `ASSIGNMENT_NOT_FOUND` dùng chung cho ID không tồn tại, người gọi không phải người nhận hoặc ghi danh hết hiệu lực.
- Thiếu token trả 401, thiếu hoặc sai định dạng tenant trả 400, thiếu tư cách hoặc quyền trả 403 `ASSESSMENT_ACCESS_DENIED`. Bộ lọc ngoài enum trả 422 `STUDENT_ASSIGNMENT_FILTER_INVALID` với con trỏ `/status`. Lỗi dùng `application/problem+json` với correlation ID.

Metadata gồm ID bài và lớp, tên lớp, môn (có thể null), tên và loại đề từ bản phát hành, khung giờ mở/đóng, thời lượng, số lượt tối đa/đã dùng/còn lại, trạng thái, `startable` và `resumable`. API trao đổi thời gian theo UTC/ISO 8601. Portal hiển thị theo `Asia/Ho_Chi_Minh`. Thời lượng `durationSeconds: 0` biểu thị không giới hạn theo bộ đếm thời lượng. Hạn đóng vẫn áp dụng.

Vì quyền riêng tư, truy vấn và response chủ đích loại `groupLabel`, `kind`, `targetType`, `conceptIds`, `publicationId`, `workspaceId`, `items` và câu hỏi khỏi dữ liệu học sinh. ID workspace chỉ dùng nội bộ để đối chiếu cặp workspace–lớp khi phân quyền. Bài giao bổ sung hiển thị như các bài khác.

## Phân quyền theo tài khoản

Cả `@PreAuthorize` và service xác thực tài khoản hiện hành, membership STUDENT đang hoạt động và quyền ASSESSMENT_READ trong workspace của header. Server lấy ID học sinh từ `tenant.accountId()`. Workspace nguồn được suy ra từ assignment. Header tenant của học sinh xác định membership dùng để gọi API và không cấp quyền vào workspace của giáo viên.

`TenantAuthorization.isAccount` đối chiếu subject của JWT với tài khoản trong tenant context. `TenantContextFilter` dùng mã từ chối `ASSESSMENT_ACCESS_DENIED` riêng cho đường dẫn `/student-assignments`. Các đường dẫn dùng cấu hình mặc định tiếp tục trả `CROSS_TENANT_ACCESS_DENIED`.

Mỗi bài phải có recipient tường minh và ghi danh ACTIVE, lớp ACTIVE, kỳ ghi danh chưa kết thúc tại đúng cặp workspace–lớp của bài. Học sinh trong workspace W1 có thể thấy bài được giao hợp lệ tại lớp thuộc W2. Sau REMOVED, WITHDRAWN, lưu trữ lớp hoặc kết thúc kỳ, quyền đọc mất hiệu lực. Khôi phục ghi danh có thể khôi phục quyền đọc bài đã nhận. Học sinh mới vào lớp chỉ thấy bài mà mình là recipient. Bài đã đóng giữ nguyên hạn khi ghi danh thay đổi.

## Trạng thái và thứ tự

Server lấy một thời điểm UTC cho mỗi request. Thứ tự phụ là ID bài tăng dần ở cả ba bộ lọc.

| Bộ lọc | Điều kiện TM-60 | Trạng thái | Thứ tự chính |
| --- | --- | --- | --- |
| UPCOMING | `now < opensAt` | UPCOMING | Giờ mở tăng dần |
| OPEN | Bài đã mở và chưa đóng, hoặc có lượt đang làm còn hạn | OPEN khi còn lượt mới hoặc có lượt đang làm còn hạn. COMPLETED khi đã hết lượt mới và lượt cũ đã kết thúc. | Hạn đóng tăng dần |
| DONE | Đã tới giờ đóng và học sinh không còn lượt đang làm còn hạn | MISSED khi chưa dùng lượt. COMPLETED khi đã dùng lượt. | Hạn đóng giảm dần |

`attemptsRemaining = max(0, maxAttempts - attemptsUsed)`. Số lượt đã dùng bao gồm cả lượt đang làm và lượt hết giờ chưa nộp. `JdbcStudentAttempts` trả thêm `resumable` khi lượt của học sinh có trạng thái `IN_PROGRESS` và thời gian server nhỏ hơn deadline. Bài có lượt có thể tiếp tục giữ trạng thái OPEN với `startable=true` cả khi `attemptsRemaining=0`. Portal dùng tab **Đã làm / Đã kết thúc**, badge **Đã hết hạn** và footer “Bài đã hết hạn và không thể mở lại.” cho MISSED.

## Đối chiếu AC và bàn giao TM-61

- AC1 và AC2 dùng trạng thái do server tính, thông tin thời lượng và hạn từ snapshot/assignment, cùng phân trang trên các bài hợp lệ.
- AC3 và AC4 dùng đồng thời recipient và ghi danh hiện hành, kể cả khi đọc một ID cụ thể. Detail trả metadata. Portal gọi [API lượt làm bài](attempt-start.md) để mở nội dung.
- AC5 không có điều kiện Diagnostic. Học sinh chưa làm hoặc bỏ qua Diagnostic vẫn có quyền đối với bài được giao hợp lệ.
- TM-61 thực thi quyền ASSESSMENT_TAKE, khung giờ nửa mở theo D01 và giới hạn lượt trong giao dịch start. Khi hết lượt, `POST /attempts` sau khi lượt hiện tại hết hạn trả 409 `ATTEMPT_LIMIT_EXCEEDED`.
- Khi `startable=true`, portal hiển thị **Tiếp tục làm bài** nếu `resumable=true` và **Bắt đầu làm bài** nếu `resumable=false`. Cả hai gọi cùng `POST /attempts` với `assignmentId`. Server trả 200 với cùng attemptId khi lượt còn hạn.
- Bài đã hết lượt và hết hạn làm lượt hiện tại vẫn xuất hiện ở tab OPEN cho tới khi khung giờ giao bài đóng. Lúc này `attemptsRemaining=0`, `startable=false` và `resumable=false`. Portal ẩn nút làm bài khi `startable=false`. Việc chuyển bài sang DONE ở mức truy vấn được chuyển sang ticket follow-up vì truy vấn catalog thuộc assessment còn số lượt thuộc attempt. Follow-up cần read model hoặc truy vấn cross-schema được duyệt để lọc trước khi đếm và phân trang.

## Bàn giao ảnh cho portal học sinh

Người cung cấp ảnh xác nhận nguồn và giấy phép. Slot `apps/student-web/public/images/assigned-assessments/hero.webp` dùng WebP, 1536×1024, tỉ lệ 3:2, dung lượng nên dưới khoảng 200 KB, không chữ, không logo, không người và `alt=""`. Khi thiếu ảnh, portal dùng SVG clipboard có dấu tích với token `bg-brand-soft` và `text-brand`. Visual check của portal dùng SVG dự phòng cho đến khi có ảnh.

> Clean, friendly, modern flat illustration for an education platform used by Vietnamese teachers, students and parents: a tidy study desk with a clipboard checklist showing three ticked boxes, a small wall calendar with one date circled, an hourglass and an open notebook, viewed slightly from above, centered composition with generous margins for a 3:2 landscape frame, palette iris #5B67E8, soft indigo #EEF0FF, aqua #55BFAE, sky #83B5F5, sun #EBC66B on a solid #FCFCFD background, soft even lighting, calm encouraging mood, no people, no text, no logos, no watermarks.
