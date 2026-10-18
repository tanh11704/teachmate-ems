# Cấu hình policy bài đánh giá (TM-57)

Giáo viên mở **Bài đánh giá** (`/assessments`) để tạo đề nháp, chọn đề đã lưu, chỉnh policy, xem trước và lưu phiên bản mới. Đề ở đây chỉ chứa tên và policy; nội dung, phát hành và giao đề thuộc các story tiếp theo. Accommodation riêng học sinh không thuộc TM-57.

## Contract và lưu trữ

- `listAssessments`: phân trang theo cursor (`limit` 1–100, mặc định 20; `cursor` mờ), sắp xếp theo tên rồi ID (keyset `(title, id)`, index `(workspace_id, title, id)`). Snapshot hiện tại của cả trang được tải trong một truy vấn. Cursor sai trả 422 ở field `/cursor`.
- `getAssessment`: cấu hình hiện tại của một đề.
- `configureAssessmentPolicy`: `PUT /assessments/{assessmentId}` với `title`, `expectedVersion`, `policy`. Client tự tạo UUID cho đề mới và giữ ID qua các lần retry.
  - Tạo lần đầu (`expectedVersion=0`): **201**, phiên bản 1.
  - Retry cùng ID và payload, kể cả khi chạy song song với request tạo: **200**, trả phiên bản hiện có, không ghi thêm.
  - Cùng ID nhưng payload khác, hoặc `expectedVersion` cũ: **409**.
  - ID thuộc workspace khác: **404**, không ghi đè.
  - Sửa với phiên bản hiện tại: **200**, gắn phiên bản mới.
  - Response có `warnings`; cảnh báo không chặn lưu nháp.
- `previewAssessmentPolicy`: validate cấu hình, trả `serverTime`, `availabilityStatus` (`NOT_OPEN_YET` / `OPEN` / `CLOSED`), `canStartNow`, `hypotheticalStartAt` / `hypotheticalDeadlineAt` (bắt đầu ngay khi đang mở, tại `opensAt` khi chưa mở, `null` khi đã đóng), `latestFullDurationStartAt` và `warnings`. Giá trị giả định không phải deadline của attempt thật. Không lưu dữ liệu, không tạo bài làm.
- `getAssessmentPolicyVersion`: đọc snapshot lịch sử theo đề, workspace và version.

Response dùng DTO riêng của presentation (`AssessmentPolicyResponses`), không serialize trực tiếp domain record. Domain và application chỉ ném `AssessmentPolicyException` với mã lỗi và field; câu thông báo tiếng Việt do `AssessmentPolicyMessages` ở presentation dựng.

Tạo đề dùng `INSERT ... ON CONFLICT (id) DO NOTHING`: request thua cuộc chờ request kia commit rồi nhận 0 dòng, sau đó khóa dòng theo workspace để so sánh payload. Transaction không bị PostgreSQL đánh dấu lỗi vì không có unique violation. Sửa đề khóa dòng đề và cập nhật có điều kiện `current_version = previousVersion`.

Migration `V202610170001` tạo đề và snapshot với foreign key ghép workspace/đề/version, check constraint và trigger cấm update/delete snapshot. Giới hạn kỹ thuật: thời lượng 1–604800 giây, 1–100 lần làm, reconnect 0–604800 giây; số 0 tắt reconnect.

## Phân quyền

Mọi endpoint dùng `TenantContext`. `@PreAuthorize` đọc quyền trong JWT để chặn sớm; quyết định cuối nằm ở `AssessmentAuthorization`, kiểm tra effective permission trong database (membership ACTIVE trong workspace, quyền của role và override GRANT/DENY). Không liệt kê role trong code.

- Đọc cấu hình: `ASSESSMENT_MANAGE` hoặc `ASSESSMENT_REVIEW`. `ASSESSMENT_READ` không đủ vì học sinh cũng có quyền này để xem đề được giao; cấu hình và lịch chưa phát hành không trả cho học sinh. REVIEWER đọc được, không sửa được.
- Sửa và xem trước: `ASSESSMENT_MANAGE`.
- UI tách quyền đọc và quản lý: REVIEWER tải danh sách/phân trang, chọn đề và xem snapshot hiện tại trong form chỉ đọc; không có thao tác tạo, lưu hoặc preview. Submit handler cũng chặn thao tác ghi khi không có quyền quản lý.

Chưa có quy tắc sở hữu theo người tạo trong cùng workspace (giáo viên A sửa đề của giáo viên B); cần PO quyết khi có yêu cầu.

## Phân chia trách nhiệm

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
- Bắt đầu khi `opensAt <= serverNow < closesAt`. Deadline = min(bắt đầu + thời lượng, `closesAt`). Gia hạn (sự cố, accommodation) là override có audit ở TM-147, không sửa snapshot.
- Nộp bài: `AttemptPolicyEnforcement.submit` nhận `receivedAt` do luồng submit (TM-66) chụp một lần khi core-service đã nhận đủ request; chấp nhận khi `startedAt <= receivedAt <= deadline`. Không dùng giờ client hoặc header. Không có grace tự động.
- Reconnect trong grace (kể cả bằng hạn) và chưa quá deadline; không tự gia hạn; grace 0 chặn reconnect.

## Phản hồi (D07 — đã chấp nhận 2026-10-18)

- `feedbackReleaseMode`: `AFTER_WINDOW_CLOSE` (giờ server >= `closesAt`), `AFTER_FINAL_SUBMISSION`, `MANUAL_RELEASE` (sau thời điểm giáo viên công bố).
- `feedbackDetailLevel`: `SCORE_ONLY`, `SCORE_AND_CORRECTNESS`, `FULL_EXPLANATION`.
- Mọi chế độ cần bài nộp cuối và chấm xong (`FeedbackFacts`); bài đang chờ chấm tay không được coi là điểm cuối. Gate `feedback` trả mức chi tiết được phép; luồng trả kết quả (TM-67) phải loại bỏ mọi thứ vượt mức đó ở API.
- Cảnh báo `EARLY_FEEDBACK_WITH_RETAKES` khi còn nhiều lượt và phản hồi có đúng/sai trước khi đóng đề.

## Ranh giới tích hợp

`AttemptPolicyEnforcement` là application port nội bộ, không expose cho client. Các story downstream phải:

1. TM-61: kiểm tra tenant, học sinh được giao đề và quyền làm bài; trong transaction/lock của attempt, đếm số lần đã dùng ở database rồi gọi `start`; lưu `(workspaceId, assessmentId, policyVersion)`, thời điểm bắt đầu, deadline. Không nhận `policyVersion` từ client. API học sinh dùng DTO riêng, không trả đáp án.
2. TM-65 / TM-66 / TM-67: tải đúng snapshot đã lưu; lấy thời điểm mất kết nối, `receivedAt`, trạng thái nộp/chấm/công bố từ server rồi gọi gate tương ứng.
3. Khi dựng đề, áp dụng cờ shuffle và lưu thứ tự vào snapshot bài làm; reconnect giữ nguyên thứ tự.

Còn mở cho TM-58: chặn phát hành khi `WINDOW_ALREADY_CLOSED`, đóng băng policy/chế độ công bố khi đã có attempt, ràng buộc assignment với revision đã phát hành, quy tắc `maxAttempts` theo assignment và loại assessment (benchmark không cho công bố đáp án sớm).

Kiểm thử: `AssessmentPolicyTests` kiểm tra timing/limit/reconnect/feedback/preview/authorization/race tạo đề bằng Clock cố định; `AssessmentPolicyApiTests` chạy HTTP + PostgreSQL thật, kiểm tra 201/200/409, tạo đồng thời cùng ID (gồm test giữ transaction tạo đề mở bằng latch để request cạnh tranh chắc chắn chờ khóa rồi đi nhánh thua cuộc), phân trang, version, immutability, validation, tenant, REVIEWER, học sinh và revocation. Contract examples và Vitest kiểm tra payload, timezone và lỗi field.
