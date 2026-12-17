# Implement Guardian Consent and Student Data Processing Eligibility (AC3)

## Trạng thái và nguồn yêu cầu

- Story tiếp nhận: **TM-185 — Implement guardian consent and student data processing eligibility**, Backlog, theo task do người phụ trách cung cấp; liên kết **relates to TM-171** đã được ghi trong task nguồn.
- Traceability AC3 gốc: **DEFERRED TO TM-185**. Backend đã có cơ chế mặc định tắt và AC3 gốc **chưa đạt**.
- PO đã chấp thuận scope waiver AC3 cho TM-171; nghiệm thu TM-171 theo AC1, AC2, AC4 vẫn cần acceptance checks đạt.

**Trạng thái rollout:** [Backend và hợp đồng API](../engineering/guardian-consent.md) đã có cơ chế policy theo dữ liệu, consent theo mục đích và gate mặc định OFF. AC8 **PENDING PO/Legal**. D25 và luồng join giữ nguyên cho đến khi có quyết định về căn cứ enrollment tối thiểu hoặc từ chối join. Không bật production trước khi PO/Legal duyệt policy, nguồn residency đã xác minh, quy trình quan hệ/tranh chấp, chính sách chuyển tiếp và D25/AC3.

## Mục tiêu

Là **học sinh cần sự đồng ý của người giám hộ**, tôi muốn việc thu thập, xử lý và chia sẻ dữ liệu học tập được kiểm tra theo mục đích và sự cho phép hiện hành, để dữ liệu chỉ được sử dụng sau xác nhận cần thiết và người giám hộ có thể xem lại, thu hồi hoặc yêu cầu xử lý tranh chấp.

## AC3 gốc được giữ nguyên từ TM-171

**Đồng ý của người giám hộ**

- **Given** học sinh dưới độ tuổi PO quy định
- **Then** dữ liệu học tập chỉ được thu thập sau khi người giám hộ xác nhận

Không đánh dấu AC3 gốc là passed chỉ vì đã có bản thiết kế, account, enrollment, link phụ huynh hoặc consent do học sinh tự khai. **Student Consent V1 không tương đương Guardian Consent** và không thay thế việc xác minh người giám hộ, quan hệ hoặc phạm vi đồng ý. Căn cứ độc lập cho một mục đích phải được PO/Legal duyệt riêng và đối chiếu với AC3/D25; không tự coi đó là guardian confirmation hoặc miễn trừ mặc định.

## Phạm vi

Trong phạm vi:

- Policy theo khu vực/phiên bản, nhóm tuổi tự khai và eligibility theo mục đích.
- Hành trình guardian có tài khoản riêng, xác minh email và quan hệ, xác nhận mục đích; evidence, withdrawal và dispute.
- Kiểm tra hiện hành phía server ở ranh giới nhận dữ liệu và downstream processing cho assessment/practice, analytics, disclosure và secondary uses.
- Chính sách chuyển tiếp attempt đang diễn ra và xử lý dữ liệu cũ theo căn cứ/consent status đã duyệt.
- UI student/parent liên quan, API/contracts, audit phù hợp, kiểm thử security và rollout có điều kiện.

Ngoài phạm vi:

- Viết lại join-code/enrollment của TM-37 hoặc tự sửa D25.
- Xây lại parent-linking của TM-35; tích hợp implementation/contract thật của story đó.
- Tự quyết định tuổi pháp lý, khu vực, căn cứ xử lý, retention period hoặc chứng nhận tuân thủ.
- Bật consent hoặc chạy migration production trước các phê duyệt/phụ thuộc; xóa, ẩn danh, backfill consent hay đổi kết quả lịch sử tự động.

## Phụ thuộc và điều kiện sẵn sàng

| Phụ thuộc                          | Bằng chứng cần có trước kích hoạt                                                                                                                                                                                                                      |
| ---------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| TM-35 — parent-student linking     | Task nguồn báo Done; cần tích hợp và kiểm chứng API/luồng quan hệ thật. Đã tích hợp guardian-links, route `/guardian-links/accept` và email verification; cần tích hợp/kiểm chứng thực tế. TM-35 không đồng nghĩa guardian consent đã tồn tại. |
| PO/Legal — policy VN               | Policy được duyệt/công bố theo phiên bản: nhóm tuổi/ngưỡng, yêu cầu pháp lý áp dụng, mục đích/căn cứ, hiệu lực, retention và yêu cầu verification. Không hardcode tuổi chưa duyệt.                                                                     |
| Identity/residency verification    | Cách chọn khu vực dựa trên thông tin account/residency đã xác minh; không chỉ locale/IP hoặc suy miễn trừ từ thông tin thiếu.                                                                                                                          |
| Email verification                 | Guardian tạo/đăng nhập tài khoản riêng và chứng minh quyền kiểm soát email; không coi email đã xác minh là bằng chứng quan hệ.                                                                                                                         |
| Guardian/relationship verification | Quy trình xác nhận quan hệ, xác minh bổ sung và xử lý thủ công khi tranh chấp được phê duyệt, triển khai.                                                                                                                                              |
| Consent workflow                   | Contracts và implementation cho đồng ý theo mục đích, evidence, trạng thái hiện hành, expiry, withdrawal và dispute.                                                                                                                                   |
| Processing/legacy policy           | PO/Legal duyệt căn cứ enrollment/disclosure/processing, in-flight attempts, withdrawal, historical access, retention/deletion và audit evidence trước enforcement/migration.                                                                           |

Các ranh giới dưới đây đã được chốt về **thiết kế sản phẩm**, không phải phê duyệt căn cứ pháp lý hay quyền kích hoạt. Enforcement/collection rollout tiếp tục chưa được kích hoạt cho tới khi policy và workflow bắt buộc được duyệt, triển khai và kiểm chứng.

## Acceptance Criteria

### AC1 — Policy và nhóm tuổi theo phiên bản

- **Given** policy VN được PO/Legal công bố và các workflow bắt buộc đã có
- **When** xác định eligibility của học sinh
- **Then** dùng nhóm tuổi tự khai và thông tin account/residency đã xác minh để chọn policy hiện hành; gắn quyết định với khu vực, phiên bản, mục đích và hiệu lực.
- **Given** tuổi, khu vực hoặc policy thiếu/không rõ
- **Then** không suy ra miễn trừ; không cho phép xử lý phụ thuộc consent trên cơ sở thông tin thiếu, không bật collection/enforcement bằng ngưỡng mặc định chưa duyệt.

### AC2 — Guardian confirmation và bằng chứng

- **Given** guardian dùng tài khoản riêng và đã qua email-control/relationship verification theo policy
- **When** guardian xác nhận phạm vi đồng ý cho học sinh
- **Then** lưu evidence xác định guardian, học sinh, thời gian, mục đích và phiên bản policy; hỗ trợ xem lại, thu hồi và tranh chấp/xác minh bổ sung.
- **Then** email đã xác minh, invitation code, link hoặc Student Consent V1 riêng lẻ không thể tạo guardian consent hay quyền xem dữ liệu.

### AC3 — Eligibility hiện hành và trạng thái không đủ điều kiện

- **Given** một thao tác thu thập, xử lý hoặc tiết lộ dữ liệu cho một mục đích
- **When** server nhận yêu cầu hoặc downstream processor xử lý
- **Then** đánh giá authorization/consent hiện hành theo đúng mục đích, học sinh và policy trước xử lý; không chỉ tin JWT/cache cũ.
- **Given** required consent thiếu, không rõ, hết hạn, đã thu hồi hoặc đang tranh chấp
- **Then** coi là không đủ cho consent-dependent processing; kiểm tra lại tại các ranh giới nhận dữ liệu và downstream reuse, kể cả outbox/consumer.

### AC4 — Assessments / Practice

- **Given** học sinh cần guardian consent cho mục đích học tập tương ứng
- **When** bắt đầu assessment/practice có thu dữ liệu, thu câu trả lời, autosave, submission, scoring, tạo feedback hoặc learner uploads
- **Then** cấm thao tác trước xử lý nếu không có consent hợp lệ đang hiệu lực hoặc căn cứ pháp lý riêng được phê duyệt cho mục đích đó.
- **Then** phải có chính sách chuyển tiếp an toàn được duyệt cho in-progress attempts trước enforcement rollout; không âm thầm bỏ dữ liệu lịch sử/bài đã nộp.

### AC5 — Analytics và hồ sơ học tập

- **Given** cần thu/xử lý telemetry học tập gắn học sinh, mastery/ability estimates, adaptive recommendations, behavioral profiling hoặc downstream analytics
- **When** không có authorization hợp lệ theo mục đích
- **Then** không thu/xử lý hoặc tái sử dụng downstream; enrollment không tự tạo analytics/mastery/behavior profile.
- **Then** security/operational records cần căn cứ riêng được ghi nhận, trường dữ liệu tối thiểu, quyền hạn chế và retention được duyệt; không dùng chúng để lách giới hạn analytics.

### AC6 — Sharing và bảo vệ tenant/học sinh

- **Given** guardian/đối tượng khác yêu cầu dữ liệu học tập của học sinh
- **When** truy cập dữ liệu
- **Then** kiểm tra tại thời điểm truy cập quan hệ phụ huynh–con đang active và được ủy quyền, permission phù hợp và căn cứ hợp lệ cho tiết lộ cụ thể.
- **Then** link, invitation code hoặc verified email không tự cấp disclosure permission; hỗ trợ revoke/dispute và ngăn cross-student/cross-tenant access.

### AC7 — Research / Model Training / Optional Telemetry

- **Given** nghiên cứu, model training hoặc optional telemetry dùng consent làm căn cứ
- **When** bắt đầu xử lý hoặc tái sử dụng dữ liệu
- **Then** yêu cầu opt-in tường minh, riêng theo mục đích; enrollment, assessment participation và guardian consent cho core learning không suy ra quyền secondary uses.
- **When** consent bị thu hồi
- **Then** chặn xử lý phụ thuộc consent và downstream reuse trong tương lai, theo nghĩa vụ retention riêng được phê duyệt.

### AC8 — D25 và enrollment tối thiểu

- **Given** vẫn giữ sự tách biệt giữa classroom join và guardian consent theo D25
- **When** tạo enrollment cho học sinh cần consent
- **Then** chỉ lưu identity, class reference, status và audit cần thiết khi có căn cứ độc lập được duyệt; không tạo attempt/analytics/mastery/behavior telemetry từ enrollment.
- **Given** không có căn cứ được duyệt
- **Then** không tạo enrollment mới cho nhóm cần consent; PO/Legal phải giải quyết xung đột D25/AC3 và contract trước rollout. Không âm thầm đổi join contract hoặc mặc định đã có căn cứ.

### AC9 — Dữ liệu cũ và chuyển tiếp an toàn

- **Given** account/enrollment hoặc dữ liệu học tập đã tồn tại
- **When** phân loại eligibility/consent hoặc chuẩn bị migration
- **Then** không suy consent từ dữ liệu hiện có; giữ verified consent đúng mục đích/policy gốc, xử lý căn cứ độc lập riêng.
- **Given** required consent thiếu, hết hạn, thu hồi hoặc tranh chấp
- **Then** dừng xử lý mới/downstream reuse phụ thuộc consent và hạn chế truy cập chờ review theo policy được duyệt.
- **Then** giữ lịch sử/kết quả nguyên vẹn trước khi policy retention/access/migration, in-flight handling, withdrawal, deletion và audit evidence được duyệt. Không tự xóa, ẩn danh, backfill consent hoặc đổi kết quả; mọi migration cần dry run và bằng chứng bảo toàn dữ liệu được duyệt.

### AC10 — Kiểm chứng và điều kiện nghiệm thu

- **Given** policy và workflow đã được duyệt, triển khai
- **When** chạy kiểm thử xuyên suốt và kiểm tra rollout
- **Then** chứng minh AC3 gốc bằng guardian confirmation thật; không dùng Student Consent V1 hoặc mock/bypass làm bằng chứng passed.
- **Then** có test happy path, unknown/expired/withdrawn/disputed consent, policy change, unauthorized/unverified guardian, cross-student/tenant, current authorization sau revoke, duplicate confirmation/retry, downstream reuse và không mất bài đang làm/đã nộp.
- **Then** student/parent UI có loading, empty, error/retry, permission-denied, responsive và keyboard accessibility; API/contracts, migration, audit và documentation đồng bộ.
- **Then** required checks, compatibility với develop, security/integration tests và review phải đạt trước nghiệm thu; không bật rollout khi policy/workflow/căn cứ còn thiếu.

## Bằng chứng nghiệm thu cần cung cấp

- Policy được PO/Legal phê duyệt/công bố và quyết định xử lý D25/AC3.
- Contracts và kết quả tích hợp TM-35, email/guardian verification, consent/revoke/dispute.
- Test report cho từng AC, migration dry run, audit/evidence mẫu an toàn, UI capture và review.
- Không đánh dấu AC3 gốc passed hoặc TM-171 được nghiệm thu chỉ vì draft/story mới đã được tạo.

## Traceability và nghiệm thu

- TM-185 tiếp nhận nguyên AC3 của TM-171; giữ các AC và phụ thuộc ở trên trong quá trình refinement/triển khai.
- Task nguồn ghi `relates to` TM-171 và PO chấp thuận scope waiver. [Decision register](../process/decision-register.md#d21-tm-171) và [onboarding traceability](../engineering/student-parent-onboarding.md) ghi nhận quyết định này.
- TM-171 nghiệm thu AC1, AC2, AC4 sau tích hợp và required checks; AC3 không passed và chỉ được nghiệm thu trong TM-185 khi có bằng chứng end-to-end.
- Không coi Student Consent V1 hoặc waiver là Guardian Consent, phê duyệt pháp lý hoặc quyền bật rollout.
