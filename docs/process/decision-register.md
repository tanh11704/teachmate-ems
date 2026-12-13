# Decision register — Jira backlog TM

Các quyết định sản phẩm / kỹ thuật được tham chiếu từ nhiều issue. Issue chỉ ghi mã (ví dụ **D01**) trong mục "Câu hỏi mở"; nội dung đầy đủ nằm ở đây. Khi một quyết định được chốt, cập nhật cột Trạng thái và ghi ngày, người quyết định.

Trạng thái:

- **Đề xuất** — chưa được duyệt; không triển khai trường hợp biên liên quan cho tới khi chốt.
- **Đã chấp nhận** — đã có trong SRS / ADR; chỉ cần xác nhận chi tiết triển khai.

| Mã | Chủ đề | Đề xuất / quy tắc | Người quyết định | Trạng thái | Issue |
| --- | --- | --- | --- | --- | --- |
| D01 | Múi giờ, nộp sát deadline | Lưu/so sánh UTC; deadline = min(startedAt + duration, closesAt), gia hạn chỉ qua override có audit. Start khi `opensAt <= serverNow < closesAt`; nộp khi `receivedAt <= deadline`, `receivedAt` chụp một lần khi core-service nhận đủ request, không dùng giờ client. Không grace tự động; retry sau hạn chỉ trả biên nhận của lần nộp đã ghi bền vững | PO + Backend | Đã chấp nhận (PO, 2026-10-18) | TM-57, TM-58, TM-61, TM-63, TM-66, TM-147 |
| D02 | Nhiều attempt đồng thời, hai tab | Một attempt ACTIVE cho mỗi học sinh / assignment khi policy chỉ cho một lần; resume cùng ID; optimistic locking | PO + Backend | Đề xuất | TM-61, TM-65 |
| D03 | Autosave sai thứ tự, nhiều tab | PUT và DELETE dùng `expectedVersion`; bản cũ trả 409 `ANSWER_VERSION_CONFLICT` kèm giá trị, phiên bản và thời điểm lưu hiện hành. Portal cảnh báo, thay bản nháp bằng bản máy chủ và hủy các lần ghi đang chờ của câu. Học sinh có thể nhập lại. | PO + FE + BE | Đã chấp nhận theo chỉ dẫn người yêu cầu (2026-12-12) | TM-64, TM-65 |
| D04 | Cùng idempotency key, khác payload | Trả lại response cũ khi payload giống; trả 409 `IDEMPOTENCY_KEY_REUSED` khi khác. Receipt idempotency của submit không có TTL: lưu vĩnh viễn, không purge (nhất quán với biên nhận bất biến D05 và retry sau hạn D01). Receipt REST create thuộc TM-180 có TTL 24 giờ kể từ giao dịch tạo thành công; hết hạn cùng key được coi là request mới. Trong TTL, cùng payload replay và khác payload trả 409. Quyết định TTL REST create theo chỉ dẫn người yêu cầu ngày 27/11/2026; không đổi chính sách submit. | PO + Backend | Đã chấp nhận (PO + Backend, 2026-11-27) | TM-66, TM-180 |
| D05 | Autosave đến sau khi nộp | Lưu hoặc xóa sau khi rời `IN_PROGRESS` trả 409 `ATTEMPT_NOT_IN_PROGRESS` trước khi kiểm tra phiên bản. Soát trạng thái và ghi trong cùng giao dịch giữ khóa dòng lượt làm. Portal khóa nhập và dừng hàng đợi. Biên nhận bất biến; sửa điểm đi qua audit riêng. TM-66 kiểm thử tích hợp với `SUBMITTED`. | PO + Backend | Quy tắc autosave đã được người yêu cầu chốt (2026-12-12) | TM-64, TM-66, TM-67 |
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
| D21 | Quyền người giám hộ học sinh chưa thành niên | Xác nhận quan hệ phụ huynh – học sinh và sự đồng ý trước khi xem dữ liệu / liên hệ. [Ranh giới thiết kế TM-171](#d21-tm-171) đã được chốt; PO chấp thuận scope waiver AC3 cho TM-171; TM-185 tiếp nhận (relates to). AC3 DEFERRED TO TM-185, chưa đạt. TM-171 nghiệm thu AC1/AC2/AC4, còn chờ acceptance checks; chưa có phê duyệt pháp lý/kích hoạt consent. | PO + Legal | Đề xuất | TM-171, TM-185, TM-35, TM-102, TM-168 |
| D22 | Hạng mục P2 có chặn release không | Không chặn; PO ghi hoãn hoặc giới hạn thời gian PoC; không cam kết hoàn thiện production | PO + Scrum Master | Đề xuất | TM-125, TM-130, TM-132, TM-137 |
| D23 | Cách đếm học sinh hoạt động để tính phí | Đếm học sinh duy nhất theo workspace và tháng giờ Việt Nam. Lượt ghi danh phải chồng lấn chu kỳ. Kết thúc tại mốc rời lớp hoặc lưu trữ lớp, lấy mốc sớm hơn. Miễn lượt kết thúc trước 24 giờ. [Quy tắc và ví dụ](../engineering/subscription-plans.md#đếm-học-sinh-hoạt-động). | PO + Backend | Đã chốt | TM-107, TM-108 |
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

## D21-TM-171


| Mục đích | Ranh giới thiết kế được chấp nhận |
| --- | --- |
| Assessments / Practice | Với học sinh cần consent người giám hộ, cấm bắt đầu assessment/practice có thu dữ liệu, thu câu trả lời, autosave, submission, scoring, tạo feedback và learner uploads nếu mục đích tương ứng không có consent hợp lệ đang hiệu lực hoặc căn cứ pháp lý riêng được duyệt. Kiểm tra eligibility phía server trước xử lý. Chính sách chuyển tiếp an toàn cho attempt đang diễn ra phải được duyệt trước rollout; không âm thầm bỏ dữ liệu lịch sử hoặc bài đã nộp. |
| Analytics | Không thu hoặc xử lý telemetry học tập gắn học sinh, ước lượng mastery/ability, khuyến nghị thích ứng, behavioral profiling hoặc downstream analytics khi thiếu authorization hợp lệ theo mục đích. Bản ghi security/operations cần căn cứ pháp lý riêng được ghi nhận, trường dữ liệu tối thiểu, quyền truy cập hạn chế và retention được duyệt. Enrollment không tự tạo analytics profile. |
| Sharing | Link phụ huynh–học sinh, invitation code hoặc email đã xác minh không tự cấp quyền tiết lộ dữ liệu học tập. Cần quan hệ phụ huynh–con đang active và được ủy quyền, permission phù hợp và căn cứ hợp lệ cho mục đích tiết lộ cụ thể. Kiểm tra lại khi truy cập; hỗ trợ thu hồi/tranh chấp, chặn cross-student và cross-tenant. |
| Research / Model Training | Yêu cầu opt-in tường minh, riêng theo mục đích cho nghiên cứu, model training và optional telemetry khi consent là căn cứ áp dụng. Enrollment, tham gia assessment hoặc guardian consent cho học tập cốt lõi không suy ra quyền dùng thứ cấp. Withdrawal phải chặn xử lý phụ thuộc consent và downstream reuse trong tương lai, tuân theo nghĩa vụ retention riêng được duyệt. |

Quy tắc xuyên suốt:

- Giữ D25: classroom join tách khỏi guardian consent, không mặc định enrollment có căn cứ độc lập. Chỉ tạo enrollment tối thiểu (identity, class reference, status và audit cần thiết) khi có căn cứ riêng được duyệt. Nếu thiếu căn cứ cho học sinh cần consent, không tạo enrollment mới; trình PO/Legal giải quyết xung đột D25/AC3 thay vì âm thầm sửa join contract.
- Consent thiếu, chưa rõ, hết hạn, đã thu hồi hoặc đang tranh chấp đều không đủ cho xử lý phụ thuộc consent. Thiếu tuổi, khu vực hoặc policy không suy ra miễn trừ.
- Dùng eligibility hiện hành phía server ở ranh giới nhận dữ liệu và downstream processing; không chỉ tin JWT cũ. Không tạo attempts, analytics, mastery hoặc behavioral telemetry từ enrollment.
- Policy phải có phiên bản theo khu vực, VN là khu vực đầu tiên; chọn khu vực bằng thông tin account/residency đã xác minh, không chỉ locale/IP. Không hardcode tuổi chưa duyệt; chưa thu nhóm tuổi hoặc kích hoạt enforcement trước khi policy và các workflow được phê duyệt, triển khai.
- Guardian dùng tài khoản riêng, xác minh quyền kiểm soát email, xác nhận quan hệ và mục đích. Evidence phải xác định người đồng ý, học sinh, thời gian, mục đích và phiên bản policy; có xác minh bổ sung/xử lý thủ công khi tranh chấp. Email đã xác minh không tự chứng minh quan hệ.
- Giữ dữ liệu lịch sử nguyên vẹn đến khi có policy retention/access/migration được duyệt. Legacy classification chỉ là nền thiết kế: giữ consent đã xác minh đúng phạm vi/policy gốc, xử lý căn cứ độc lập riêng; khi required consent thiếu/hết hạn/thu hồi/tranh chấp thì dừng xử lý mới và downstream reuse phụ thuộc consent, hạn chế truy cập chờ review. Các quy tắc này chưa được thực thi trong runtime. Không tự xóa, ẩn danh, backfill consent hoặc đổi kết quả lịch sử.

Các điều kiện của story consent tiếp nhận và điểm chặn bàn giao TM-171 phải báo cáo riêng:

1. **Policy/Legal của story tiếp nhận:** policy VN, nhóm tuổi, căn cứ áp dụng, verification requirements, retention, quyền xem lịch sử, in-flight attempts, withdrawal, deletion và audit evidence phải được duyệt/công bố trước kích hoạt hoặc migration.
2. **TM-35/workflow của story tiếp nhận:** TM-35 Done; đã tích hợp guardian-links, route `/guardian-links/accept` và email verification.  guardian verification và consent workflow vẫn là phụ thuộc của TM-185. Không đồng nhất việc TM-35 Done với AC3 hoàn tất. Các điều kiện này được chuyển theo AC3, không tự mở rộng lại phạm vi triển khai TM-171.
3. **Hạ tầng kiểm thử:** xác nhận Docker/OrbStack cho Testcontainers; ghi kết quả thực tế, không bỏ hoặc nới test khi hạ tầng thiếu.
4. **Compatibility:** kiểm tra develop sau tích hợp do người phụ trách thực hiện; không bỏ qua lỗi compatibility hoặc tạo PR ready-to-merge khi required checks còn lỗi.

Chi tiết kỹ thuật và phân biệt thiết kế đã duyệt với hành vi runtime: [Student and parent onboarding](../engineering/student-parent-onboarding.md).

PO đã chấp thuận **scope waiver AC3 cho TM-171**, nghiệm thu theo AC1/AC2/AC4. **TM-185** tiếp nhận AC3, Backlog, `relates to` TM-171 theo task nguồn. [Đặc tả AC3 được bảo toàn](../product/guardian-consent-ac3-follow-up.md). AC3 **DEFERRED TO TM-185**, không passed; Student Consent V1 không thay thế Guardian Consent. Waiver không phê duyệt căn cứ pháp lý hoặc quyền rollout. Required checks và tích hợp develop vẫn phải đạt trước nghiệm thu TM-171; không thay đổi trạng thái D21/D25 hoặc báo đã sửa Jira.


## TM-103 — phạm vi thông báo (27/11/2026)

| Mã | Quyết định | Người quyết định | Trạng thái |
| --- | --- | --- | --- |
| TM103-SCOPE | TM-103 giao hạ tầng chung (inbox in-app, email bất đồng bộ có trạng thái gửi, khử trùng theo `eventId` + người nhận, template) với trigger duy nhất là `assessment.assigned` (TM-59). Người nhận lấy từ danh sách recipient của assignment qua port của module assessment theo `assignmentId`; không dùng `assessment.published` (target vẫn `{}`). Thông báo kết quả / cảnh báo rủi ro / báo cáo chuyển sang ticket follow-up, bị chặn bởi các story attempt/scoring (TM-61…TM-67) và risk/reporting | Chỉ dẫn người dùng 27/11/2026 | Đã chốt cho TM-103 |
| TM103-RESULT | Thông báo kết quả (follow-up) chỉ gửi cho học sinh sở hữu attempt, tại thời điểm feedback được công bố theo `feedbackReleaseMode` (D07) — qua event công bố riêng (ví dụ `attempt.feedback_released`), không phát khi `attempt.scored`. Nội dung tuân `feedbackDetailLevel`, không chứa đáp án / PII thừa | Chỉ dẫn người dùng 27/11/2026 | Đã chốt hướng; schema event do story scoring định nghĩa |

## TM-104 — tùy chọn thông báo (27/11/2026)

Nguồn: HUMAN DECISIONS do người yêu cầu cung cấp; quyết định của Claude CLI theo yêu cầu của Anh. Đã chốt trong phạm vi TM-104:

- Cả bốn loại `assignment`, `result`, `risk`, `report` đều tùy chọn ở cả hai kênh in-app và email; không có loại bắt buộc trong nhóm này.
- Mặc định theo tài khoản: in-app bật, email tắt cho cả bốn loại. Email chỉ gửi sau opt-in, không gửi bù.
- Email xác minh tài khoản và lời mời nằm ngoài TM-104, giữ nguyên hành vi hiện tại.
- Preference không cấp thêm quyền và không vượt quy tắc công bố. Kiểm tra lại preference trước mỗi lần gửi, kể cả retry.
- Email chỉ chứa thông tin chung và liên kết; không chứa điểm hoặc chi tiết nhạy cảm.

TM-103 đã được tích hợp từ develop tại a646ea8. TM-104 bổ sung preference cho bốn loại, thực thi trên luồng assignment delivery/retry hiện có; không giả lập producer cho result/risk/report. Các producer này vẫn thuộc follow-up đã ghi trong TM103-SCOPE. Kiểm tra đầy đủ của automation và PO nghiệm thu vẫn là bước bàn giao riêng.

## TM-111 — kiểm duyệt lạm dụng

| Hạng mục | Quyết định | Trạng thái |
| --- | --- | --- |
| Phạm vi đối tượng | `ACCOUNT` cho hành vi, tên hiển thị và ảnh đại diện | Đã chốt |
| Quyền | `MODERATION_MANAGE` cho `SYSTEM_ADMIN` tại PLATFORM, thêm `SYSTEM_MANAGE` khi khóa hoặc đảo khóa | Đã chốt |
| Ẩn | Bỏ liên kết ảnh đại diện để dùng ảnh mặc định và giữ media. Thu hồi URL cũ là việc theo dõi | Đã chốt |
| Người báo cáo | Mọi tài khoản ACTIVE đã xác minh. Slice D1 dùng roster giáo viên và menu của học sinh, phụ huynh | Đã chốt |
| Thông báo | Inbox cho tài khoản chịu quyết định và phản hồi chung cho người báo cáo khi đóng hồ sơ. Email chung chỉ cho LOCK đến địa chỉ đã xác minh | Đã chốt |
| Chống spam | Một báo cáo mỗi người trong hồ sơ đang mở và 10 báo cáo trong 24 giờ | Đã chốt |
| Khiếu nại | Tài khoản chịu quyết định, một lần trong 14 ngày, moderator độc lập xét. Khi bị khóa, liên hệ hỗ trợ có xác minh | Đã chốt |
| Bằng chứng | Mô tả văn bản tối đa 1.000 ký tự | Đã chốt |
| Lưu giữ | Tạm giữ toàn bộ. Đề xuất ẩn danh hóa mô tả của hồ sơ đã đóng sau 12 tháng và giữ quyết định, audit theo ADR-008 | Chờ PO và Privacy |

Xem [hợp đồng và quy tắc kiểm duyệt](../engineering/abuse-moderation.md) cho quy trình
hỗ trợ tài khoản đang bị khóa và cấu hình gửi email.

## TM-173 — câu hỏi khi tác giả rời tổ chức (04/12/2026)

- Câu `ORGANIZATION` thuộc tổ chức. Owner hoặc manager đang hoạt động, có `MEMBERSHIP_MANAGE` và `CONTENT_READ`, được bàn giao cho thành viên khác có membership `ACTIVE` và `CONTENT_AUTHOR` trong cùng workspace.
- Tác giả đủ điều kiện khi không còn bất kỳ membership `ACTIVE` nào trong workspace. Tính cả trường hợp mọi membership bị đình chỉ và trường hợp không còn bản ghi membership.
- Lưu trữ thay tác giả cần thêm `CONTENT_REVIEW` và chỉ chuyển `APPROVED` sang `ARCHIVED`. Cả hai thao tác cần lý do. Câu `PRIVATE` tiếp tục thuộc tác giả, được giữ kín và giữ lại. Các đề đã phát hành tiếp tục dùng snapshot đã ghim.

Đã chốt theo HUMAN DECISIONS của người yêu cầu khi tiếp tục TM-173. Chi tiết vận hành và kiểm thử nằm trong [Question metadata](../engineering/question-metadata.md#bàn-giao-câu-hỏi-tm-173).

## Giả định triển khai TM-143

| Issue | Giả định triển khai |
| --- | --- |
| TM-143 | Áp dụng đề xuất D08/D16 cho phạm vi TM-143; chờ PO nghiệm thu |
