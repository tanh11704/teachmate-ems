# Decision register — Jira backlog TM

Các quyết định sản phẩm / kỹ thuật được tham chiếu từ nhiều issue. Issue chỉ ghi mã (ví dụ **D01**) trong mục "Câu hỏi mở"; nội dung đầy đủ nằm ở đây. Khi một quyết định được chốt, cập nhật cột Trạng thái và ghi ngày, người quyết định.

Trạng thái:

- **Đề xuất** — chưa được duyệt; không triển khai trường hợp biên liên quan cho tới khi chốt.
- **Đã chấp nhận** — đã có trong SRS / ADR; chỉ cần xác nhận chi tiết triển khai.

| Mã | Chủ đề | Đề xuất / quy tắc | Người quyết định | Trạng thái | Issue |
| --- | --- | --- | --- | --- | --- |
| D01 | Múi giờ, nộp sát deadline | Lưu/so sánh UTC; deadline = min(startedAt + duration, closesAt), gia hạn chỉ qua override có audit. Start khi `opensAt <= serverNow < closesAt`; nộp khi `receivedAt <= deadline`, `receivedAt` chụp một lần khi core-service nhận đủ request, không dùng giờ client. Không grace tự động; retry sau hạn chỉ trả biên nhận của lần nộp đã ghi bền vững | PO + Backend | Đã chấp nhận (PO, 2026-10-18) | TM-57, TM-58, TM-61, TM-63, TM-66, TM-147 |
| D02 | Nhiều attempt đồng thời, hai tab | Một attempt ACTIVE cho mỗi học sinh / assignment khi policy chỉ cho một lần; resume cùng ID; optimistic locking | PO + Backend | Đề xuất | TM-61, TM-65 |
| D03 | Autosave sai thứ tự, nhiều tab | `expectedVersion`; lưu cũ trả 409, client tải bản mới nhất và cảnh báo, không tự gộp | PO + FE + BE | Đề xuất | TM-64, TM-65 |
| D04 | Cùng idempotency key, khác payload | Trả lại response cũ khi payload giống; trả 409 `IDEMPOTENCY_KEY_REUSED` khi khác | PO + Backend | Đề xuất | TM-66 |
| D05 | Autosave đến sau khi nộp | Mọi lần lưu sau `SUBMITTED` trả 409; biên nhận bất biến; sửa điểm đi qua audit riêng | PO + Backend | Đề xuất | TM-64, TM-66, TM-67 |
| D06 | Mất mạng gần deadline | Không tự gia hạn; reconnect theo policy đã phát hành; server trả trạng thái chuẩn và hướng dẫn | PO + QA | Đề xuất | TM-65, TM-66 |
| D07 | Khi nào hiện đáp án / feedback | `feedbackReleaseMode` (`AFTER_WINDOW_CLOSE` / `AFTER_FINAL_SUBMISSION` / `MANUAL_RELEASE`) + `feedbackDetailLevel` (`SCORE_ONLY` / `SCORE_AND_CORRECTNESS` / `FULL_EXPLANATION`); luôn cần nộp bài cuối và chấm xong. Benchmark không công bố đáp án đầy đủ trước khi đóng đề; cảnh báo phản hồi sớm khi còn lượt; đóng băng chế độ công bố khi đã có attempt; API học sinh phải loại bỏ đáp án/giải thích bị khóa | PO + Teacher UX | Đã chấp nhận (PO, 2026-10-18) | TM-57, TM-58, TM-67 |
| D08 | Sửa câu hỏi sau khi phát hành | Snapshot bất biến; sửa ngân hàng không đổi lịch sử; chấm lại phải có lý do, điểm cũ / mới, audit | PO + Backend | Đề xuất | TM-58, TM-61, TM-143 |
| D09 | Trạng thái job import, ngưỡng tin cậy | `UPLOADED / PROCESSING / REVIEW_REQUIRED / COMMITTED / FAILED`; ngưỡng cấu hình được; không tự duyệt câu thiếu đáp án | PO + AI + Backend | Đề xuất | TM-53, TM-142 |
| D10 | File upload lỗi / độc hại | Cách ly, kiểm tra kích thước / định dạng; hàng đợi unresolved; không tự phát hành | PO + Security | Đề xuất | TM-53, TM-142 |
| D11 | Không đủ câu theo blueprint / policy lặp | Báo thiếu hụt và cho giáo viên chỉnh policy; không tự thay bằng câu khác concept | PO + Teacher UX | Đề xuất | TM-56, TM-95, TM-139, TM-140 |
| D12 | Event trễ / trùng / sai thứ tự | Khử trùng theo `eventId`; outbox at-least-once; retry / DLQ; telemetry bất đồng bộ không chặn nộp bài | Tech Lead | Đã chấp nhận | TM-69, TM-70, TM-71, TM-72 |
| D13 | Ngưỡng Student Twin đủ dữ liệu | Trạng thái maturity theo SRS; ngưỡng số do Research chốt từ pilot; không hiển thị độ tin cậy giả | PO + Research | Đề xuất | TM-76, TM-77, TM-78, TM-148 |
| D14 | Ngưỡng dùng IRT 1PL / 2PL | Quality gate cấu hình theo phiên bản thí nghiệm; chưa hardcode cỡ mẫu khi chưa benchmark | Research + PO | Đề xuất | TM-91, TM-92, TM-93 |
| D15 | Không có câu phù hợp để gợi ý | Trả `NO_ELIGIBLE_ITEMS` và fallback rule-based; giáo viên chấp nhận / sửa / từ chối; không tự giao bài | PO + AI | Đề xuất | TM-95, TM-96, TM-97 |
| D16 | Chấm lại sau khi đã công bố kết quả | Bản sửa điểm chỉ ghi thêm; thông báo một lần cho mỗi bản sửa; giữ điểm cũ / mới | PO + Backend | Đề xuất | TM-143, TM-144 |
| D17 | Cảnh báo gian lận sai và kỷ luật | Tín hiệu có bằng chứng và độ tin cậy; giáo viên quyết định; không tự hủy bài | PO + Security | Đã chấp nhận | TM-145, TM-146 |
| D18 | Đã thanh toán nhưng cấp license lỗi | Ghi `CONFIRMED` + outbox + đối soát retry; cuối cùng `LICENSE_GRANTED`; xử lý trùng idempotent | PO + Backend | Đề xuất | TM-156, TM-157, TM-158 |
| D19 | Hoàn tiền / thu hồi license với đề đã phát hành | Thu hồi quyền dùng về sau; giữ snapshot đề đã phát hành và audit; điều khoản license do PO chốt | PO + Legal | Đề xuất | TM-156, TM-157, TM-158 |
| D20 | Vị trí và đồng ý công khai hồ sơ | Opt-in, làm mờ vị trí, liên hệ qua người giám hộ; PO chọn độ phân giải và thời gian lưu | PO + Security | Đề xuất | TM-165 – TM-169 |
| D21 | Quyền người giám hộ học sinh chưa thành niên | Xác nhận quan hệ phụ huynh – học sinh và sự đồng ý trước khi xem dữ liệu / liên hệ | PO + Legal | Đề xuất | TM-102, TM-168 |
| D22 | Hạng mục P2 có chặn release không | Không chặn; PO ghi hoãn hoặc giới hạn thời gian PoC; không cam kết hoàn thiện production | PO + Scrum Master | Đề xuất | TM-125, TM-130, TM-132, TM-137 |
| D23 | Cách đếm học sinh hoạt động để tính phí | Đếm học sinh đang ghi danh khác nhau theo workspace / chu kỳ; chốt quy tắc vào / rời giữa chu kỳ | PO + Backend | Đề xuất | TM-107, TM-108 |
| D24 | Thu hồi quyền khi JWT chưa hết hạn | Ứng dụng kiểm tra membership đang active ở mỗi request; không chỉ tin claim cũ | Tech Lead | Đã chấp nhận | TM-34, TM-41, TM-109 |
| D25 | Consent trong luồng join TM-37 | Bỏ consent khỏi classroom join; chỉ kiểm tra điều kiện lớp và quyền/membership. Parent modules TM-35/TM-102 chỉ đọc dữ liệu con theo quyền riêng, không chặn hành vi lớp. | Chỉ dẫn người dùng 18/10/2026 | Đã chấp nhận theo chỉ dẫn | TM-37, TM-35, TM-102 |


## TM-48 — quyết định triển khai ngày 2026-10-19

Đã chốt bởi người yêu cầu trong trao đổi triển khai; chưa thay thế PO nghiệm thu AC/DoD. Các quyết định này chỉ chốt phạm vi TM-48, không tự duyệt toàn bộ D08/D16 về quy trình chấm lại.

| Mã | Quyết định | Trạng thái / phạm vi | Issue liên quan |
| --- | --- | --- | --- |
| TM48-B1/B2 | Quyền snapshot đi theo đề; QUESTIONBANK gọi AssessmentAccessVerifier độc lập; không nhận quyền do caller tự khai; tách nội dung không đáp án và grading key | Đã chốt A; module đề implement verifier kiểm quyền thực; chưa có verifier thì từ chối | TM-48, story đề/bài làm, TM-143 |
| TM48-PRIVATE | Cho ghim PRIVATE; chỉ cấp quyền trên phiên bản đã ghim; không đổi visibility ngân hàng; hiển thị thông báo cho người ra đề | Đã chốt A; UI xác nhận publish tích hợp khi có module đề | TM-48, story đề |
| TM48-B3 | Chỉ xoá cứng câu hỏi chưa từng phát hành; đã ghim phải Lưu trữ; dấu vết xoá tối thiểu tồn tại độc lập. Workspace chỉ deactivate trong giai đoạn này | Đã chốt B/A; thời hạn lưu trữ và job ẩn danh/xoá chưa được chốt, cần ticket riêng | TM-48, ticket retention workspace cần tạo |
| TM48-AC2 | Port truy vết có phân trang, index và test trong TM-48; UI theo tên đề/bài làm ở story sau | Đã chốt B; cần liên kết task hiển thị ở TM-143/story đề | TM-48, TM-143 |
| TM48-HISTORY | Chia sẻ câu hỏi hiện tại không lộ các revision PRIVATE cũ | Đã chốt giữ kín | TM-48 |

Chi tiết contract, migration, demo và nội dung cần ghi Jira: [Question metadata](../engineering/question-metadata.md#jira-handoff--decisions-from-2026-10-19).


Bổ sung sau review TM-48 ngày 2026-10-19: bỏ AuthorizedAssessmentContext public; dùng out-port verifier với mặc định từ chối. Snapshot lưu qua document schemaVersion V1, hỗ trợ legacy backfill V0; API trả DTO riêng. Bảng question_deletions giữ actor/time/version/correlation và không cascade theo nội dung bị xoá. Đây là phần sửa triển khai theo review, không phải PO sign-off.


## TM-35 — liên kết phụ huynh (29/10/2026)

| Mã | Quyết định / đề xuất | Người quyết định | Trạng thái |
| --- | --- | --- | --- |
| TM35-EMAIL | Mã/link xác nhận chỉ gửi tới email phụ huynh, không trả cho người mời; SMTP bắt buộc để hoàn tất liên kết. Không coi email tài khoản tự khai là đã xác minh hộp thư. | Người yêu cầu, HUMAN DECISIONS 29/10/2026 | Đã chốt trong phạm vi TM-35 |
| TM35-DEFAULTS | Học sinh hoặc ORG_OWNER/ORG_MANAGER ở ORGANIZATION khởi tạo; một trong hai bên parent/student được hủy; lý do tùy chọn ≤500 ký tự; TTL 7 ngày; chỉ tên học sinh/ngày liên kết; không thêm event. | Theo kế hoạch triển khai; PO + Legal xem xét | Đề xuất |

D21 giữ nguyên **Đề xuất**. Cơ chế SMTP xác minh sở hữu hộp thư, chưa phải phê duyệt pháp lý về quan hệ người giám hộ. Phối hợp onboarding với TM-171; TM-102/TM-168 phải dùng gate theo request. Xem [guardian links](../engineering/guardian-links.md).
