# Phát hành đề (TM-58)

Teacher-web `/assessments` có panel **Kiểm tra và phát hành**. Phát hành là thao tác xác nhận của giáo viên; không tự phát hành nội dung AI và không giao bài cho học sinh. Giao bài thuộc TM-59.

## Contract và transaction

- `GET /assessments/{assessmentId}/publication-readiness`: chỉ đọc, snapshot nhất quán; trả phiên bản policy/danh sách, tổng câu/điểm, giờ server, lịch, blocker, warning và publication gần nhất.
- `PUT /assessments/{assessmentId}/publications/{publicationId}`: client tạo UUID, gửi `expectedPolicyVersion` và `expectedItemsVersion`. Tạo thành công trả 201, phát lại trả 200. UUID cũ với payload khác trả 409. UUID thuộc tenant khác trả 404.
- `GET /assessments/{assessmentId}/publications/{publicationId}`: đọc revision bất biến, gồm tác giả, thời điểm UTC, policy và các tham chiếu câu đã ghim. Không trả đáp án.

Đọc yêu cầu `ASSESSMENT_MANAGE` hoặc `ASSESSMENT_REVIEW`. Phát hành yêu cầu đồng thời `ASSESSMENT_MANAGE`, `CONTENT_READ`, `CONTENT_AUTHOR`; không thêm giới hạn người sở hữu trong cùng workspace. Membership ACTIVE và effective permissions được kiểm tra lại ở application boundary. Mọi lookup tài nguyên lọc workspace.

Transaction khóa hàng assessment, rồi advisory lock UUID publication. Unique `(workspace_id, assessment_id, policy_version, items_version)` khử trùng double-click dùng UUID khác. Replay UUID có thể đọc bản cũ sau khi draft đã sửa; version mới phải được kiểm tra với draft hiện tại trước khi tạo publication. Chỉ lần tạo mới ghi snapshot publication, ghim câu, đánh dấu PUBLISHED và thêm outbox. Lỗi pin do race rollback toàn bộ transaction; không nuốt lỗi từ questionbank transaction đã đánh dấu rollback-only.

## Điều kiện phát hành

| Blocker | Điều kiện |
| --- | --- |
| ASSESSMENT_HAS_NO_ITEMS | Danh sách rỗng |
| ITEM_NOT_FOUND | Không tồn tại hoặc không còn quyền nhìn thấy |
| ITEM_NOT_READY | Lifecycle/đáp án không hợp lệ |
| ITEM_LICENSE_REQUIRED | Cần license hợp lệ |
| ITEM_VERSION_OUTDATED | Phiên bản đã chọn không còn là hiện tại |
| WINDOW_ALREADY_CLOSED | Giờ server >= closesAt |
| MOCK_FULL_FEEDBACK_BEFORE_CLOSE | MOCK + FULL_EXPLANATION không dùng AFTER_WINDOW_CLOSE |
| FEEDBACK_FROZEN | Có attempt và tăng mức chi tiết hoặc chuyển sang tự động sớm hơn |
| BLUEPRINT_GENERATION_INCOMPLETE | Lượt sinh gần nhất chưa đủ câu |
| BLUEPRINT_OUTDATED | Ma trận đã đổi sau lượt sinh |
| ITEMS_CHANGED_AFTER_GENERATION | Danh sách/điểm đã đổi sau lượt sinh; phải sinh lại |

Blocker thông thường trả 422 problem+json, có errors theo JSON Pointer. FEEDBACK_FROZEN trả 409 theo quyết định người phụ trách. `DURATION_EXCEEDS_WINDOW` là warning rõ, không chặn. `WINDOW_ALREADY_CLOSED` vẫn không chặn lưu draft. Ma trận chưa có lượt sinh không áp các blocker handoff sinh đề.

## Revision và dữ liệu bất biến

Migration `V202611170001` thêm `assessment_publications` và `assessment_publication_items`. FK ghép ràng buộc workspace, assessment, policy snapshot; trigger cấm update/delete trên cả hai bảng. Không có FK xuyên context tới questionbank.

`publicationId` là khóa pin truyền vào `QuestionSnapshotUseCase.publish`, được lưu trong cột `assessment_id` của `questionbank.question_publications`. Mỗi revision có ID riêng để revision sau không ghi đè pin revision trước. Snapshot policy và thứ tự/điểm/questionVersion của publication không đổi khi ngân hàng hoặc working copy sửa.

Sau lần phát hành đầu, assessment giữ status PUBLISHED và vẫn sửa được như working copy (thay đổi có chủ đích so với TM-57). Chỉ lần phát hành tiếp tạo revision mới. TM-59 phải lưu `(workspaceId, publicationId)`, từ đó xác định cả policyVersion và itemsVersion. Chuyển assignment sang revision khác là hành động riêng, có quyền và audit; TM-58 không triển khai giao bài hoặc thay revision assignment.

Verifier questionbank hiểu tham số `assessmentId` là publicationId. PUBLISH yêu cầu publication cùng workspace và quyền quản lý hiện hành. TM-61 cho phép CONTENT_FOR_ATTEMPT khi attempt thuộc đúng học sinh, workspace và publication. Luồng đọc kiểm tra recipient và ghi danh trước khi lấy nội dung. GRADING_KEY, RECORD_ATTEMPT và TRACE_USAGE thuộc các story tích hợp sau.

## D07 và bàn giao TM-61

TM-61 hoàn tất phần backend AC8 bằng `JdbcAttemptActivity`. Start giữ khóa `FOR SHARE` trên dòng assessment đến khi lưu xong attempt, cùng dòng mà giao dịch publish khóa `FOR UPDATE` trước khi kiểm tra feedback. Publish đọc hoạt động theo workspace và assessment, gồm cả lượt hết hạn. Kiểm thử tích hợp dùng attempt thật để xác nhận 409 khi tăng mức feedback và xác nhận lượt cũ giữ snapshot sau khi phát hành revision mới. Xem [Bắt đầu và đọc lượt làm bài](attempt-start.md).

Cho phép MANUAL_RELEASE, nhưng gate phản hồi chặn trước closesAt theo giờ server. Luồng công bố thủ công tương lai phải chặn hành động ghi trước closesAt, kiểm tra quyền và audit; gate đọc không thay thế các kiểm tra đó. Khi đã có attempt, chuyển từ MANUAL_RELEASE hoặc AFTER_WINDOW_CLOSE sang AFTER_FINAL_SUBMISSION bị chặn; tăng mức chi tiết cũng bị chặn. Công bố bổ sung phải là hành động riêng.

Chỉ MOCK + FULL_EXPLANATION bắt buộc AFTER_WINDOW_CLOSE, kể cả khi chọn MANUAL_RELEASE. DIAGNOSTIC không áp. Common Benchmark FR-AS-04 chưa có model; khi bổ sung phải áp cùng quy tắc. `maxAttempts` theo `(studentId, assignmentId)`; retake/reset minh bạch và có audit thuộc downstream.

## Event và vận hành

`assessment.published` schemaVersion 1 được ghi qua transactional outbox, aggregateId là assessmentId. Giữ required payload `assessmentId`, `target`, `policy`, `version`; target là `{}` vì TM-59 sở hữu đối tượng giao bài. Field bổ sung optional: publicationId, revisionNumber, itemsVersion, itemCount, totalPoints (chuỗi decimal), publishedBy, publishedAt. Event không chứa nội dung/đáp án câu hỏi. Consumer cần khử trùng theo eventId.

Migration forward-only; giữ các snapshot và pin khi rollback ứng dụng. Không sửa migration cũ hoặc xóa lịch sử để quay về behavior read-only. Trước PR, người phụ trách cập nhật/rebase develop và chạy required CI. TM-58 không triển khai công bố bổ sung, assignment, attempt hoặc chấm lại.
