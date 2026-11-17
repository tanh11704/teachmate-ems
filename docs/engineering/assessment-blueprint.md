# Sinh đề từ ma trận (TM-56)

Giáo viên lưu ma trận concept × mức độ nhận thức trên đề DRAFT, chọn seed và sinh
một danh sách câu dùng chung. Hệ thống không phát hành đề, không tạo câu hỏi và
không áp dụng policy lặp theo học sinh của TM-140.

## Contract

- `GET /assessments/{assessmentId}/blueprint`: phiên bản ma trận, `itemsVersion`,
  điểm mỗi câu, nhãn concept, số ứng viên hiện tại và lượt sinh gần nhất.
- `PUT` cùng URL: `expectedBlueprintVersion`, `pointsPerItem`, `cells` gồm
  `conceptId`, `cognitiveLevel`, `questionCount`. Thứ tự mảng là thứ tự ô.
- `PUT /assessments/{assessmentId}/blueprint-generations/{generationId}`:
  `blueprintVersion`, `expectedItemsVersion`, `seed` tùy chọn. UUID do client tạo;
  không cần Idempotency-Key. Tạo lượt sinh trả 201; cùng UUID/payload trả 200 với
  kết quả đã lưu, không chọn lại. generatedAt chuẩn hóa microsecond để response
  ban đầu và replay giữ đúng độ chính xác TIMESTAMPTZ. Dùng UUID với payload khác trả 409.
- Tối đa 50 ô, tổng tối đa 200 câu; không trùng cặp concept/mức độ. Điểm đồng đều
  từ 0,01 đến 100, tối đa hai chữ số thập phân. Có thể chỉnh điểm từng câu sau đó
  trong composer. Seed là số nguyên từ 0 đến 9007199254740991, an toàn với JS.
- Lỗi 422 chứa JSON Pointer như `/cells/0/conceptId`. Phiên bản ma trận/danh sách
  cũ trả 409; không tự gộp dữ liệu. GET chưa có ma trận trả version 0, cells rỗng.

## Chọn ứng viên

“Độ khó” ở đây là `cognitiveLevel`: Nhận biết, Thông hiểu, Vận dụng, Vận dụng cao.
Difficulty thực nghiệm thay đổi theo bài làm nên không được dùng làm trục ma trận.
Câu khớp ô khi revision hiện tại có mức nhận thức tương ứng và map tới concept,
bao gồm cả concept chính và phụ, tương tự bộ lọc ngân hàng.

Ứng viên phải thuộc workspace, actor đọc được, có cấu hình đáp án hợp lệ và phân
phối được: PRIVATE READY của chính tác giả, hoặc ORGANIZATION/PLATFORM APPROVED.
Không chọn DRAFT, REVIEW, ARCHIVED hoặc LICENSED. Adapter gọi public port của
questionbank; assessment không đọc bảng nội bộ của questionbank/curriculum.

Mỗi ô truy vấn tối đa 1000+1 câu theo id; dùng 1000 câu đầu và kiểm tra đáp án
trong bộ nhớ. `CandidatePool.truncated` ghi nhận vượt giới hạn ở public port.
Số “Có sẵn” là số ứng viên hợp lệ được xét trong giới hạn này, không phải tổng
ngân hàng. Giới hạn deterministic này thiên về id thấp; UI chưa hiển thị cờ truncated.

`SEEDED_SHUFFLE_V1` sắp xếp mỗi pool theo UUID (thứ tự `UUID.compareTo` của Java),
dùng một `java.util.Random(seed)` chung, partial Fisher–Yates theo thứ tự ô. Câu đã
chọn bị loại khỏi các ô sau, một questionId xuất hiện tối đa một lần. Vì vậy câu
đa concept có thể bị ô trước dùng hết dù ô sau khan hiếm hơn; không tự tối ưu hoặc
đổi thứ tự ô. Coverage available đếm trước loại trùng giữa các ô, selected đếm sau.

Fingerprint SHA-256 hex mã hóa UTF-8 chuỗi canonical: tên thuật toán, blueprint
version, seed (mỗi giá trị một dòng), rồi từng ô `position|conceptId|level|count`,
các dòng `questionId|version` theo thứ tự UUID và dòng `;` kết thúc ô. Cùng seed và
blueprint chỉ tái lập lựa chọn khi pool không đổi. Fingerprint giúp phát hiện pool
thay đổi; không thể khôi phục pool cũ vì không lưu toàn bộ ứng viên.

## Lưu và thiếu độ phủ

Khóa dòng assessment tuần tự hóa save/generate với composer. Advisory transaction
lock theo UUID lượt sinh tuần tự hóa việc dùng cùng UUID giữa các đề/workspace,
tránh unique violation hoặc merge nhầm history khi hai request chạy đồng thời. Blueprint versions,
lượt sinh và các hàng con bất biến, lưu người thao tác, UTC timestamp, seed/source,
algorithm, fingerprint, phiên bản danh sách trước/sau và coverage từng ô.

Khi mọi ô đủ, APPLIED thay toàn bộ danh sách nháp trong cùng transaction với lượt
sinh, dùng điểm mỗi câu đã lưu. UI yêu cầu xác nhận nếu danh sách từng được lưu;
thay đổi composer chưa lưu sẽ mất khi composer tải lại.

Nếu thiếu dù chỉ một câu, lưu INCOMPLETE và các ô thiếu; danh sách nháp giữ nguyên.
Không áp dụng từng phần, không thay bằng concept/mức độ khác, không sửa ma trận.
Giáo viên chỉnh ma trận hoặc bổ sung ngân hàng rồi sinh lượt mới. D11 giữ nguyên
trạng thái trong decision register; hành vi trên theo kế hoạch được giao cho TM-56.

## Quyền và tenant

| Thao tác | Quyền hiện hành trong workspace |
| --- | --- |
| Xem ma trận/coverage | ASSESSMENT_MANAGE hoặc ASSESSMENT_REVIEW |
| Lưu ma trận working copy | ASSESSMENT_MANAGE; concept phải nhìn thấy qua curriculum |
| Sinh đề working copy (kể cả replay) | ASSESSMENT_MANAGE và CONTENT_READ |
| Xem số ứng viên | CONTENT_READ; thiếu quyền thì availableCount = null |

Theo quyết định người yêu cầu, không giới hạn ownerId/môn/lớp ngoài permission
workspace. Membership phải ACTIVE; token cũ không giữ quyền đã bị thu hồi. Resource
khác tenant trả 404; concept khác tenant/không nhìn thấy trả 422. Reviewer và đề
PUBLISHED vẫn sửa working copy; publication cũ bất biến theo [TM-58](assessment-publication.md). Không trả đáp án đúng qua preview danh sách câu. Public query
curriculum `labels` dùng noRollbackFor cho CurriculumAccessDeniedException: caller
có thể trả nhãn null mà không bị đánh dấu transaction rollback-only. Không đổi
quyền hoặc hành vi lỗi của endpoint curriculum.

Migration `V202611130001__create_assessment_blueprints.sql` thêm blueprint_version,
assessment_blueprints/cells, blueprint_generations/cells/items, checks, tenant FKs,
index latest và trigger cấm UPDATE/DELETE. Reference concept/question không có FK
xuyên context. `findGeneration` thay tên `find` của generation port để tránh trùng
chữ ký khác kiểu trả về khi một adapter triển khai cả hai store.

## Bàn giao TM-58

TM-56 không bổ sung endpoint publish. TM-58 phải chặn phát hành nếu lượt sinh gần
nhất INCOMPLETE, `blueprintVersion` đã cũ, `resultItemsVersion` không khớp danh sách
hiện tại hoặc câu không còn đủ quyền/eligibility. Với INCOMPLETE, UI so phiên bản
hiện tại với baseItemsVersion (resultItemsVersion là null) để tránh báo nhầm đã sửa.
UI cảnh báo khi danh sách được
chỉnh sau lượt sinh; coverage là bằng chứng của lượt sinh, không xác nhận publish.

## Kiểm tra và ảnh nghiệm thu

Chạy Testcontainers với Docker/OrbStack, Maven tests/verify; chạy Vitest assessments,
typecheck/lint/build teacher-web, OpenAPI/contracts và `make check`. Backend kiểm
tra cross-tenant, PRIVATE giáo viên khác, suspended membership, reviewer, thiếu
CONTENT_READ, replay/version conflict và trigger bất biến.

Khởi động `make dev-infra`, `make backend`, `pnpm dev:teacher`. Với giáo viên có
ASSESSMENT_MANAGE + CONTENT_READ, tạo câu READY ở hai concept × hai mức nhận thức;
lưu policy, thêm ma trận, lưu và sinh đủ/thiếu. Kiểm tra items chỉ đổi ở APPLIED;
seed/version/fingerprint giữ trong GET. Dùng tab khác sửa ma trận/items để kiểm tra
409; đăng nhập reviewer và mở đề PUBLISHED để kiểm tra sửa working copy. Kiểm tra keyboard,
focus ring, xác nhận thay danh sách, không có horizontal overflow ở 360×800 và
1280×800. Lưu PNG dưới `.ui-evidence/tm56-{empty,cells,applied,incomplete,readonly}-{360,1280}.png`,
không commit evidence. Ảnh fixture UI (nếu có) không thay thế kiểm thử luồng backend thật.

Quy tắc phát hành, revision và bàn giao downstream: [Phát hành đề TM-58](assessment-publication.md). PUBLISHED là working copy có thể sửa; publication cũ giữ nguyên.
