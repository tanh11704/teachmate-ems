# Loại đề và cấu hình policy bài đánh giá (TM-54, TM-57)

Giáo viên mở **Bài đánh giá** (`/assessments`) để tạo đề nháp, chọn đề đã lưu, chỉnh policy, xem trước và lưu phiên bản mới. Đề ở đây chứa loại, tên, trạng thái, chủ sở hữu và policy; nội dung, phát hành và giao đề thuộc các story tiếp theo. Accommodation riêng học sinh không thuộc TM-57.

## Contract và lưu trữ

- `listAssessments`: phân trang theo cursor (`limit` 1–100, mặc định 20; `cursor` mờ), sắp xếp theo tên rồi ID (keyset `(title, id)`, index `(workspace_id, title, id)`). Snapshot hiện tại của cả trang được tải trong một truy vấn. Cursor sai trả 422 ở field `/cursor`.
- `getAssessment`: cấu hình hiện tại của một đề.
- `configureAssessmentPolicy`: `PUT /assessments/{assessmentId}` với `title`, `type`, `expectedVersion`, `policy`. Client tự tạo UUID cho đề mới và giữ ID qua các lần retry.
  - Tạo lần đầu (`expectedVersion=0`): **201**, phiên bản 1.
  - Retry cùng ID và payload, kể cả khi chạy song song với request tạo: **200**, trả phiên bản hiện có, không ghi thêm.
  - Cùng ID nhưng payload khác, hoặc `expectedVersion` cũ: **409**.
  - ID thuộc workspace khác: **404**, không ghi đè.
  - Sửa với phiên bản hiện tại: **200**, gắn phiên bản mới.
  - `type`: `QUIZ`, `HOMEWORK`, `DIAGNOSTIC`, `MOCK`, `DRILL`. Có thể đổi loại Draft; policy đã nhập được giữ nguyên, không tự áp lại preset. Type tham gia so sánh retry và cập nhật cùng version.
  - `status`: tạo mới luôn `DRAFT`. Đề `PUBLISHED` vẫn sửa được như working copy; chỉ phát hành lại mới tạo publication bất biến. Xem [TM-58](assessment-publication.md).
  - `ownerId` lấy từ tài khoản tạo đề ở `TenantContext`, bất biến khi sửa; `workspaceId` và owner không nhận từ request. Giữ nguyên phân quyền theo `ASSESSMENT_MANAGE`.
  - Response có `warnings`; cảnh báo không chặn lưu nháp.
- `previewAssessmentPolicy`: validate cấu hình, trả `serverTime`, `availabilityStatus` (`NOT_OPEN_YET` / `OPEN` / `CLOSED`), `canStartNow`, `hypotheticalStartAt` / `hypotheticalDeadlineAt` (bắt đầu ngay khi đang mở, tại `opensAt` khi chưa mở, `null` khi đã đóng), `latestFullDurationStartAt` và `warnings`. Giá trị giả định không phải deadline của attempt thật. Không lưu dữ liệu, không tạo bài làm.
- `getAssessmentPolicyVersion`: đọc snapshot lịch sử theo đề, workspace và version.

Response dùng DTO riêng của presentation (`AssessmentPolicyResponses`), không serialize trực tiếp domain record. Domain và application chỉ ném `AssessmentPolicyException` với mã lỗi và field; câu thông báo tiếng Việt do `AssessmentPolicyMessages` ở presentation dựng.

Tạo đề dùng `INSERT ... ON CONFLICT DO NOTHING` để xử lý cả khóa chính `id` và unique constraint `(workspace_id, id)`: request thua cuộc chờ request kia commit rồi nhận 0 dòng, sau đó khóa dòng theo workspace để so sánh payload. Nếu chỉ chỉ định conflict target `(id)`, INSERT đồng thời vẫn có thể vi phạm unique constraint ghép và làm transaction lỗi. Các lỗi check/foreign key vẫn được trả về bình thường. Sửa đề khóa dòng đề và cập nhật có điều kiện `current_version = previousVersion`.

Migration `V202610170001` tạo đề và snapshot với foreign key ghép workspace/đề/version, check constraint và trigger cấm update/delete snapshot. Migration `V202610280001` thêm type/status/owner; dữ liệu cũ được gán QUIZ/DRAFT và backfill owner từ created_by của snapshot version 1. Migration bỏ default sau backfill và cho phép thời lượng 0. `AssessmentMigrationTests` nâng cấp database ở phiên bản trước TM-54 với hai snapshot khác người tạo, kiểm tra owner lấy từ version 1, snapshot giữ nguyên, Flyway validate/re-run và các cột mới không còn default. Giới hạn kỹ thuật: thời lượng 0–604800 giây (0 = không giới hạn theo lượt), 1–100 lần làm, reconnect 0–604800 giây; số 0 tắt reconnect.

## Phân quyền

Mọi endpoint dùng `TenantContext`. `@PreAuthorize` đọc quyền trong JWT để chặn sớm; quyết định cuối nằm ở `AssessmentAuthorization`, kiểm tra effective permission trong database (membership ACTIVE trong workspace, quyền của role và override GRANT/DENY). Không liệt kê role trong code.

- Đọc cấu hình: `ASSESSMENT_MANAGE` hoặc `ASSESSMENT_REVIEW`. `ASSESSMENT_READ` không đủ vì học sinh cũng có quyền này để xem đề được giao; cấu hình và lịch chưa phát hành không trả cho học sinh. REVIEWER đọc được, không sửa được.
- Sửa và xem trước: `ASSESSMENT_MANAGE`.
- UI tách quyền đọc và quản lý: REVIEWER tải danh sách/phân trang, chọn đề và xem snapshot hiện tại trong form chỉ đọc; không có thao tác tạo, lưu hoặc preview. Submit handler cũng chặn thao tác ghi khi không có quyền quản lý.

Chưa có quy tắc sở hữu theo người tạo trong cùng workspace (giáo viên A sửa đề của giáo viên B); cần PO quyết khi có yêu cầu.

## Phân chia trách nhiệm

Soạn danh sách câu thủ công: [Assessment composition](assessment-composition.md).

- `AssessmentPolicy`: invariant của policy và các gate theo thời gian (start, submit, reconnect, feedback). `PolicyWarning`: mỗi cảnh báo tự mang điều kiện của nó; thêm cảnh báo không sửa `AssessmentPolicy`.
- `Assessment`: invariant của đề, quy tắc revise phiên bản, retry và stale write; `Revision` trả assessment và cờ `changed`.
- `AssessmentConfigurationService` điều phối transaction cấu hình và trả `Outcome` (`CREATED` / `REVISED` / `UNCHANGED`); controller ánh xạ sang 201/200.
- `AssessmentQueryService` chỉ đọc qua `AssessmentReader`; `AssessmentConfigurationService` chỉ dùng `AssessmentWriter`; `AssessmentPolicyPreviewService` không phụ thuộc persistence.
- `AssessmentAuthorization` phụ thuộc port `WorkspacePermissions` của module assessment; adapter `RbacWorkspacePermissions` nối sang identity.
- `JpaAssessmentStore` chỉ xử lý persistence theo tenant, lock và append snapshot.
- `Clock` UTC dùng chung của core-service được inject cho các use case dùng thời gian.
- Frontend: `useAssessmentPolicies` quản lý request và trạng thái; `AssessmentPolicies` render form; `policyLabels` giữ nhãn hiển thị.

## Thời gian và nộp bài (D01 — đã chấp nhận 2026-10-18)

- API và database dùng UTC instant; UI nhập và hiển thị theo Asia/Ho_Chi_Minh, độ chính xác đến giây.
- Bắt đầu khi `opensAt <= serverNow < closesAt`. Deadline = min(bắt đầu + thời lượng, `closesAt`); khi thời lượng bằng 0, deadline là `closesAt`. Gia hạn (sự cố, accommodation) là override có audit ở TM-147, không sửa snapshot.
- Nộp bài: TM-66 chụp `receivedAt` một lần khi core-service đã nhận đủ request và kiểm tra `startedAt <= receivedAt <= attempt.deadline`. `AttemptPolicyEnforcement.submit` hiện tính lại hạn từ policy gốc. TM-66 cần dùng hạn cá nhân đã lưu để xử lý [thời gian thêm TM-147](attempt-start.md#thời-gian-thêm-theo-học-sinh-tm-147). Giờ client và header không tham gia so sánh. Không có grace tự động.
- Reconnect trong grace (kể cả bằng hạn) và chưa quá deadline; không tự gia hạn; grace 0 chặn reconnect.

## Phản hồi (D07 — đã chấp nhận 2026-10-18)

- `feedbackReleaseMode`: `AFTER_WINDOW_CLOSE` (giờ server >= `closesAt`), `AFTER_FINAL_SUBMISSION`, `MANUAL_RELEASE` (sau thời điểm giáo viên công bố).
- `feedbackDetailLevel`: `SCORE_ONLY`, `SCORE_AND_CORRECTNESS`, `FULL_EXPLANATION`.
- Mọi chế độ cần bài nộp cuối và chấm xong (`FeedbackFacts`); bài đang chờ chấm tay không được coi là điểm cuối. Gate `feedback` trả mức chi tiết được phép; luồng trả kết quả (TM-67) phải loại bỏ mọi thứ vượt mức đó ở API.
- Cảnh báo `EARLY_FEEDBACK_WITH_RETAKES` khi còn nhiều lượt và phản hồi có đúng/sai trước khi đóng đề.

## Ranh giới tích hợp

`AttemptPolicyEnforcement` là application port nội bộ, không expose cho client. Các story downstream phải:

1. [TM-61](attempt-start.md) kiểm tra membership STUDENT, quyền ASSESSMENT_TAKE, recipient và ghi danh. Trong transaction start, module attempt đếm lượt dưới khóa theo workspace, assignment và học sinh rồi gọi `start` với phần giao giữa hai khung giờ. Attempt lưu `(workspaceId, assessmentId, policyVersion)`, thời điểm bắt đầu và deadline do `StartDecision` trả về. API học sinh chỉ nhận `assignmentId` và dùng DTO riêng.
2. TM-65 / TM-66 / TM-67: tải đúng snapshot đã lưu; lấy thời điểm mất kết nối, `receivedAt`, trạng thái nộp/chấm/công bố từ server rồi gọi gate tương ứng.
3. Khi dựng đề, áp dụng cờ shuffle và lưu thứ tự vào snapshot bài làm; reconnect giữ nguyên thứ tự.

[Quy tắc chấm và API kết quả TM-67](attempt-scoring.md) mô tả điểm, biên nhận, lọc phản hồi và công bố thủ công.

[Phát hành và bàn giao TM-58](assessment-publication.md) quy định blocker, revision, quyền và khóa dùng chung với TM-61 để thực thi AC8.

Kiểm thử: `AssessmentPolicyTests` kiểm tra timing/limit/reconnect/feedback/preview/authorization/race tạo đề bằng Clock cố định; `AssessmentPolicyApiTests` chạy HTTP + PostgreSQL thật, kiểm tra 201/200/409, tạo đồng thời cùng ID (gồm test giữ transaction tạo đề mở bằng latch để request cạnh tranh chắc chắn chờ khóa rồi đi nhánh thua cuộc), phân trang, version, immutability, validation, tenant, REVIEWER, học sinh và revocation. Contract examples và Vitest kiểm tra payload, timezone và lỗi field.

## Preset v1 theo loại (TM-54 — bảng được PO duyệt)

`policyPresets.ts` giữ catalog `assessmentPresetsV1` có phiên bản 1, chỉ dùng điền sẵn khi tạo đề mới. Khi thay đổi mặc định trong tương lai, tạo phiên bản catalog mới; không sửa v1 hoặc áp lại lên đề đã lưu. Giáo viên được sửa mọi giá trị trong Draft. API lưu toàn bộ giá trị thực tế trong policy snapshot bất biến, không tra lại preset khi mở đề/làm bài; version của snapshot là version cấu hình đã lưu, độc lập với version catalog preset. Không có preset editor/API mới trong TM-54. Theo phạm vi prefill frontend của kế hoạch, Draft không lưu presetVersion/presetType nguồn; không thể truy ngược catalog đã dùng chỉ từ snapshot sau khi giáo viên ghi đè. Nếu cần audit nguồn preset thì cần PO chốt yêu cầu riêng, không đồng nhất version policy với version preset.

| Cấu hình | QUIZ | HOMEWORK | DIAGNOSTIC | MOCK | DRILL |
| --- | --- | --- | --- | --- | --- |
| Thời lượng (giây) | 900 | 0 (không giới hạn) | 1800 | 3600 | 600 |
| Số lượt làm | 1 | 3 | 1 | 1 | 3 |
| Công bố phản hồi | Sau nộp cuối và chấm xong | Sau nộp cuối và chấm xong | Sau nộp cuối và chấm xong | Sau đóng đề và chấm xong | Sau nộp cuối và chấm xong |
| Mức phản hồi | SCORE_AND_CORRECTNESS | FULL_EXPLANATION | SCORE_ONLY | SCORE_AND_CORRECTNESS | FULL_EXPLANATION |
| Trộn câu/đáp án | Bật/Bật | Tắt/Tắt | Bật/Bật | Bật/Bật | Bật/Bật |
| Reconnect grace (giây) | 120 | 300 | 120 | 120 | 120 |

Nhãn loại: Quiz, Bài tập, Kiểm tra chẩn đoán, Thi thử, Luyện tập theo giờ. “Điểm + đáp án” trong bảng PO dùng mức `SCORE_AND_CORRECTNESS` sẵn có của TM-57; TM-54 không thêm cơ chế trả đáp án học sinh.

`opensAt`/`closesAt` để trống trong preset để giáo viên nhập lịch thực tế, theo kế hoạch ban đầu; không tự đặt lịch ngày/giờ chưa được duyệt. Bắt buộc giờ đóng sau giờ mở ở UI, domain và database. Không giới hạn thời lượng không bỏ giới hạn cửa sổ mở đề. Reconnect grace chỉ kiểm soát quyền kết nối lại, **không dừng đồng hồ, không tự gia hạn deadline**.

Đề PUBLISHED sửa được như working copy; snapshot policy cũ không update/delete được và attempt integration tiếp tục đọc đúng version đã gắn. Việc tạo published assessment/attempt snapshot thuộc TM-58/TM-61; TM-54 không thêm publish hoặc attempt flow.

Đã bỏ POST /assessments stub chưa triển khai khỏi OpenAPI; PUT là luồng tạo/sửa duy nhất. Request hiện yêu cầu type nên backend và teacher web cần phát hành đồng bộ; client cũ thiếu type nhận 422. Số 0 mở rộng miền giá trị durationSeconds, client tính deadline phải tuân thủ quy ước trên.

## Migration contract 0.17.0 → 0.18.0 được duyệt cho TM-54

Theo quyết định của người phụ trách, `contracts/openapi/migrations/approved.yaml` ghi nhận đúng 5 thay đổi: xóa POST /assessments chưa triển khai; bắt buộc ConfigureAssessmentPolicyRequest.type và Assessment.type/status/ownerId. Không phải bảo đảm tương thích ngược cho client cũ; đây là migration có chủ đích.

Gate chỉ chấp nhận migration khi đồng thời khớp fromVersion=0.17.0, toVersion=0.18.0, đủ 5 thay đổi và SHA-256 của nội dung trước/sau ở các cấu trúc liên quan. Dấu vân tay tính trên dữ liệu YAML đã parse với object key sắp xếp, không phụ thuộc format. Cả schema enum AssessmentType/AssessmentStatus cũng được ràng buộc để thay đổi sau `$ref` không lọt qua. Các lỗi ngoài danh sách vẫn làm gate thất bại. Không có wildcard hay cơ chế tự miễn lỗi chỉ nhờ tăng version; migration không áp dụng cho phiên bản kế tiếp.

Kế hoạch chuyển đổi:

1. Dùng Flyway V202610280001 để nâng cấp dữ liệu: đề cũ thành QUIZ/DRAFT; owner lấy từ snapshot version 1; snapshot lịch sử giữ nguyên. Migration database là forward-only như các migration khác.
2. Phát hành backend và teacher web hỗ trợ type đồng bộ. Client phải gửi type khi PUT; phiên giao diện cũ cần tải lại. Không chuyển client sang POST; PUT tiếp tục là luồng tạo/sửa.
3. **Thay đổi ngữ nghĩa durationSeconds trong response: từ miền 1–604800 sang 0–604800; 0 = không giới hạn thời lượng theo lượt. Client không được tính start + 0 làm deadline; phải dùng closesAt.** Giá trị mặc định chỉ áp khi tạo Draft mới; đề cũ và attempt integration tiếp tục dùng policy snapshot đã lưu. durationSeconds=0 nghĩa là không giới hạn theo lượt, không bỏ closesAt và không dừng đồng hồ khi mất mạng.
4. Chạy `pnpm test:contracts --baseline-ref <base-commit>` và `make check`. Gate in rõ `Accepted approved OpenAPI migration TM-54: 5 changes (0.17.0 -> 0.18.0)`; mọi lỗi khác phải được sửa. Thay đổi nội dung ràng buộc, danh sách lỗi hoặc phiên bản cần quyết định mới, không tự cập nhật hash để làm gate xanh.

`scripts/openapi-compatibility.test.mjs` dùng fixture lịch sử cố định cho cả hai phiên bản, kiểm tra migration hợp lệ và từ chối thiếu/sai approval, sai phiên bản, định nghĩa bị đổi, xóa operation/response/schema/property hay thêm field bắt buộc ngoài phạm vi. Fixture không phụ thuộc HEAD hoặc contract hiện hành sau khi các issue tiếp theo tăng phiên bản.

## Chính sách lặp câu hỏi (TM-140)

Cấu hình lặp được mở rộng trong snapshot TM-57, API cấu hình/xem trước và form **Lặp lại câu hỏi** trên teacher-web. Selector và persistence có application port nội bộ. [TM-67](attempt-scoring.md) ghi exposure và outcome khi nộp và chấm bài. Phạm vi nghiệm thu TM-140 đã được người dùng duyệt gồm cấu hình policy, domain selector, port nội bộ, persistence và UI form. AC2/AC3 được nghiệm thu bằng test domain, port, API và migration.

Các quyết định trực tiếp của người dùng khi tiếp tục TM-140 thay thế các giả định tương ứng trong kế hoạch ban đầu:

- `UNSEEN_ONLY`: chỉ chọn câu học sinh chưa gặp; báo số câu thiếu, không dùng câu đã gặp để bù.
- `PREVIOUSLY_INCORRECT`: chỉ chọn câu có kết quả chấm gần nhất là sai; không có lịch sử hoặc chưa chấm thì không đủ điều kiện, không fallback sang câu chưa gặp. Khi tổng hợp, kết quả gần nhất được xác định theo `outcome_recorded_at`, sau đó `exposed_at` và `attempt_id` để thứ tự ổn định khi trùng thời điểm.
- `ALLOW_REPEAT`: cho phép lặp, vẫn phải thỏa khoảng cách và giới hạn exposure nếu cấu hình.
- `MIXED`: kết hợp câu chưa gặp với câu có kết quả chấm gần nhất là sai. Tỷ lệ chưa gặp phải từ 1–99%; mục tiêu là `(requestedCount * unseenPercent + 50) / 100` với phép chia nguyên. Chọn theo quota trước, sau đó được bù từ nhóm hợp lệ còn lại theo thứ tự ứng viên. Không bỏ qua khoảng cách/giới hạn để bù. `ratioAdjusted=true` khi có bù; TM-56 phải thông báo cho giáo viên tỷ lệ đã đổi, sử dụng mục tiêu và các item đã chọn để hiển thị tỷ lệ thực tế. Vẫn báo thiếu hụt nếu tổng hai nhóm hợp lệ không đủ.

`unseenPercent` chỉ có giá trị trong MIXED. `minReuseIntervalDays` là số nguyên 0–365 hoặc null; null không đặt khoảng cách tối thiểu, 0 cho phép dùng lại ngay nếu các điều kiện khác cho phép. So sánh theo chu kỳ 24 giờ với UTC instant: đúng bằng thời điểm exposure gần nhất cộng số ngày là đủ điều kiện. `maxExposuresPerStudent` là số nguyên 1–100 hoặc null để không đặt trần riêng. UNSEEN_ONLY yêu cầu cả khoảng cách và giới hạn là null. Null không bỏ qua chế độ lặp hoặc kiểm tra quyền.

Snapshot cũ và request bỏ qua `repetition` mặc định `ALLOW_REPEAT` với các trường còn lại null, giữ hành vi trước TM-140. Trường repetition vẫn optional trong OpenAPI để tương thích ngược; response luôn có repetition. Thay đổi repetition tạo phiên bản mới theo cơ chế revise hiện có; retry cùng payload và expectedVersion cũ giữ nguyên phiên bản. Snapshot cũ không đổi.

### Lịch sử và quyết định chọn

Exposure chỉ tính khi nộp attempt; không tính lúc bắt đầu, hiển thị câu hoặc teacher preview. Lịch sử được đếm theo `(workspace, student, canonical question identity)` qua các lớp và bài đánh giá trong workspace, giữ lại khi học sinh đổi lớp; không tổng hợp xuyên tenant. Cờ USED/UNUSED trong questionbank là thống kê toàn ngân hàng, không thay thế lịch sử này. Adapter assessment không truy cập bảng questionbank; caller phải cung cấp ID câu chuẩn từ public port của context đó.

`RepetitionPolicy.select` thuần domain, nhận thứ tự ứng viên từ caller và trả kết quả ổn định theo thứ tự đó. Từ chối requestedCount nhỏ hơn 1 và ứng viên null/trùng; kho rỗng hợp lệ và báo thiếu toàn bộ. `RepetitionSelection` trả các item/reason, số loại trừ theo lý do, shortfall, targetUnseenCount và ratioAdjusted. Những câu hợp lệ không được chọn do đã đủ quota không bị tính là bị loại bởi policy.

Migration mới `V202611050001` bổ sung repetition cho snapshot bất biến, bảng exposure, quyết định và item quyết định. Quyết định lưu student/workspace, assessment, policyVersion, thời điểm, thứ tự/reason từng câu, số loại trừ, shortfall và thông tin điều chỉnh tỷ lệ. Quyết định và item cấm UPDATE/DELETE. Không có idempotency key cho quyết định; caller sinh đề phải sở hữu idempotency nếu retry cần dùng lại cùng quyết định.

### Trách nhiệm tích hợp chuyển sang các story tiếp theo

- `QuestionRepetitionSelection.select` là port nội bộ dùng khi sinh đề. Caller kiểm tra quyền và điều kiện người nhận, dùng version và ID câu từ server. Port tải snapshot bằng workspace/assessment/version và trả ASSESSMENT_NOT_FOUND nếu thiếu snapshot. TM-61 dùng nguyên danh sách câu đã phát hành khi bắt đầu lượt làm.
- TM-66 gọi `QuestionExposureHistory.recordExposure` cho từng câu chuẩn trong bài nộp được chấp nhận, cùng transaction nộp bài, với thời điểm nộp do server ghi nhận. Retry cùng workspace/attempt/question không tăng số đếm. TM-61 không ghi exposure khi bắt đầu bài.
- TM-67 gọi `recordOutcome` sau khi có exposure và kết quả chấm; cập nhật chỉ khi timestamp mới hơn. Cùng timestamp hoặc sự kiện cũ không ghi đè. Caller phải kiểm tra quyền và ownership của attempt; adapter chỉ truy vấn trong workspace được cung cấp.
- TM-56 phải hiển thị thiếu hụt và thông báo tỷ lệ MIXED đã đổi cho giáo viên. Cảnh báo coverage ở form lưu/xem trước không thay thế thông báo trên kết quả sinh đề. Tích hợp này thuộc TM-56 và không chặn nghiệm thu TM-140 theo phạm vi đã được duyệt.

D11 trong decision register chưa được sửa trạng thái ở thay đổi này. Hành vi bù MIXED và thông báo cho giáo viên đã được người dùng duyệt trực tiếp; không cần xin xác nhận lại.

Kiểm thử bổ sung: RepetitionPolicyTests, QuestionRepetitionServiceTests, QuestionRepetitionApiTests và QuestionRepetitionMigrationTests kiểm tra lựa chọn, biên thời gian/giới hạn, bù MIXED, tenant/student isolation, audit, retry exposure, thứ tự outcome, migration snapshot cũ và immutability. Vitest kiểm tra điều kiện bật/tắt field, payload/null/0, lỗi lồng nhau, warning, preview và reviewer chỉ đọc.

Kiểm tra UI thủ công: mở `/assessments` bằng tài khoản ASSESSMENT_MANAGE; chọn lần lượt bốn chế độ, kiểm tra các field, lưu MIXED 70%/14 ngày/3 lần và đọc lại; preview để xem cảnh báo coverage. Dùng ASSESSMENT_REVIEW để kiểm tra form chỉ đọc. Chụp phần form và preview trên desktop/mobile; thông báo thiếu hụt/thay đổi tỷ lệ thực tế cần kiểm tra sau khi tích hợp TM-56.

## First demo release: skeleton 0.1.0 → 0.31.0

`main` still contains the initial unimplemented `POST /assessments` skeleton. The first demo release replaces this placeholder with the implemented `PUT /assessments/{assessmentId}` creation/update contract described above. Clients create a UUID and send `expectedVersion=0` to create a draft; retries retain that UUID.

The `first-demo-release` compatibility migration permits only removal of that exact skeleton operation for 0.1.0 → 0.31.0. Fingerprints pin both the removed placeholder and the replacement PUT operation. Other removals, required-field additions, and later version transitions retain the normal compatibility checks. The existing TM-54 approval remains restricted to 0.17.0 → 0.18.0.
