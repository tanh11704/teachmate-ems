# Giao bài bất biến (TM-59)

## API và quyền

API 0.46.0, prefix cấu hình mặc định `/api/v1`:

- `PUT /assessments/{assessmentId}/assignments/{assignmentId}`: UUID do client tạo; 201 khi tạo, 200 khi replay đúng payload, 409 ASSIGNMENT_CONFLICT khi UUID đã dùng với payload khác. Cần đồng thời ASSESSMENT_MANAGE và CLASSROOM_MANAGE, membership hiện hành; không giới hạn chủ lớp trong workspace.
- `GET /assessments/{assessmentId}/assignments`: mảng assignment, gồm recipients và lateJoinerEnrollmentIds.
- `GET /assessments/{assessmentId}/assignments/{assignmentId}`: cùng cấu trúc một phần tử. GET cần (ASSESSMENT_MANAGE hoặc ASSESSMENT_REVIEW) và CLASSROOM_READ, kể cả danh sách rỗng. STUDENT/PARENT không đọc cấu hình. REVIEWER được đọc qua phương thức ClassroomAccess kiểm tra CLASSROOM_READ không giới hạn vai trò; quyền các API roster khác không thay đổi.

Request: publicationId, classroomId, targetType (CLASSROOM/GROUP/STUDENTS), enrollmentIds (tối đa 500 cho đối tượng tường minh), groupLabel, opensAt, closesAt, kind (mặc định STANDARD), conceptIds, conceptsConfirmed. Không nhận studentId từ client. GROUP bắt buộc groupLabel đã trim 1–80 ký tự; target khác không gửi groupLabel. CLASSROOM không gửi enrollmentIds. GROUP/STUDENTS giữ thứ tự enrollmentIds để lỗi `/enrollmentIds/i` ổn định. Response có recipientCount, recipients {enrollmentId, studentId}, assignedBy/At và phạm vi concept/nhân sự xác nhận. Thành công dùng ApiResponse; lỗi dùng problem+json.

Lớp/assessment ngoài workspace trả 404; thiếu tenant 400, tenant giả mạo 403. Publication phải thuộc đúng assessment. Lớp archived trả 409, lớp không có người nhận hiện hành trả 422.

## Snapshot và chính sách giao một lần

Migration `V202611260002` tạo assessment_assignments, assessment_assignment_recipients và assessment_assignment_concepts; trigger cấm UPDATE/DELETE cả ba bảng. Assignment ghim (workspaceId, publicationId), không tham chiếu working copy. Không có FK xuyên context tới classroom.

CLASSROOM chụp đúng enrollment ACTIVE, lớp ACTIVE và period mở tại lúc giao. Không tự thêm người tham gia sau đó. GROUP là tập enrollment giáo viên chọn và đặt tên ngay khi giao, được lưu bất biến. Chỉ nhận enrollment đang hợp lệ thuộc đúng lớp/workspace.

Mỗi học sinh nhận một assessment tối đa một lần, áp dụng mọi publication: UNIQUE (workspace_id, assessment_id, student_id). Giao trùng trả 409 ASSIGNMENT_DUPLICATE_RECIPIENT với pointer enrollmentIds cho GROUP/STUDENTS và duplicateEnrollmentIds tường minh cho CLASSROOM. CLASSROOM gặp bất kỳ học sinh trùng sẽ từ chối toàn bộ; giáo viên chuyển sang STUDENTS cho người còn lại. Transaction khóa assessment trước khi kiểm tra, khóa UUID assignment để replay và ghi outbox cùng transaction. Unique constraint là lớp bảo vệ cuối, lỗi race được chuyển về 409. Replay không thêm recipient/event.

Snapshot không khóa hàng lớp: remove/join đồng thời có thể xảy ra sau snapshot. Quyền truy cập luôn kiểm tra enrollment hiện tại, nên người đã rời lớp không có quyền mở bài mới. Dữ liệu bài làm/điểm cũ được giữ.

## Khung giờ và bài bổ sung

opensAt >= policy.opensAt (nếu có), closesAt <= policy.closesAt (nếu có), closesAt > opensAt và closesAt > giờ server UTC. Lỗi 422 ASSIGNMENT_WINDOW_INVALID có pointer opensAt/closesAt. Áp dụng cả SUPPLEMENTARY để bảo vệ D07. Client gửi ISO UTC và hiển thị Asia/Ho_Chi_Minh; cần hạn dài hơn thì phát hành revision mới hoặc đề bổ sung riêng, không chuyển người đã nhận sang revision mới.

SUPPLEMENTARY chỉ dùng STUDENTS/GROUP. conceptIds có 1–100 UUID không trùng, tất cả phải resolve qua ConceptLabels.visible; conceptsConfirmed phải true. Server ghi concepts_confirmed_by từ tenant.accountId và concepts_confirmed_at từ Clock. Concept không tồn tại/không nhìn thấy trả 422 ASSIGNMENT_CONCEPT_NOT_FOUND với pointer từng phần tử; thiếu xác nhận/phạm vi trả ASSIGNMENT_CONCEPTS_REQUIRED tại /conceptIds; target CLASSROOM trả ASSIGNMENT_TARGET_INVALID tại /targetType.

Giáo viên xác nhận nội dung lớp đã dạy. TM-138 bổ sung kiểm tra độ phủ trên bản phát hành và API đọc phạm vi xác nhận.

## Port cho TM-60/61

AssignmentEligibility.check(studentId, assignmentId, now) trả publication/workspace/window nếu có recipient tường minh và ghi danh hiện hành tại đúng cặp workspace và lớp. Không phải recipient trả NOT_RECIPIENT. REMOVED/WITHDRAWN, lớp archived, sai workspace hoặc không có period mở trả ENROLLMENT_INACTIVE. Eligibility báo Window UPCOMING/OPEN/CLOSED. Use case start của TM-61 thực thi cửa sổ theo D01.

Restore/rejoin khôi phục quyền với những assignment đã nhận trước khi rời lớp nếu enrollment hiện tại hợp lệ; joinedAt/statusChangedAt không cắt quyền. Assignment giao trong thời gian vắng không tự thêm học sinh khi quay lại. lateJoinerEnrollmentIds của CLASSROOM gồm mọi enrollment hiện hành chưa nhận assessment qua bất kỳ assignment nào trong workspace, cả người được restore; giáo viên tự quyết định giao bổ sung và xác nhận concept.

## Event và ngoài phạm vi

Mỗi lần tạo ghi một outbox assessment.assigned v1, aggregateId = assessmentId, tenantId = workspace. Payload: assignmentId, assessmentId, publicationId, classroomId, kind, targetType, recipientCount, opensAt, closesAt, assignedBy, assignedAt; conceptIds chỉ cho SUPPLEMENTARY. Không có studentId/enrollmentId/tên/email. Consumer khử trùng eventId, lấy người nhận qua API/port đã kiểm tra quyền.

Ngoài phạm vi: nhóm lâu dài/CRUD nhóm/chọn lại nhóm lần trước (FR-CLS-03 là story classroom riêng), chuyển revision, revoke, reset/retake, student list TM-60 và attempt TM-61. Phần chẩn đoán tùy chọn được mô tả ở mục TM-138 bên dưới. Migration forward-only; chạy kiểm tra tương thích, CI và review trước khi merge PR vào develop.


## Lỗi đối tượng và hiệu năng truy vấn

Giao CLASSROOM bị trùng trả 409 ASSIGNMENT_DUPLICATE_RECIPIENT, `errors[].field=/classroomId` và `duplicateEnrollmentIds` chứa enrollment ID của từng học sinh đã nhận đề, để giáo viên đối chiếu roster. GROUP/STUDENTS giữ pointer `/enrollmentIds/i` và cũng có danh sách ID tường minh. Snapshot lớp sắp xếp theo joinedAt rồi enrollmentId.

Tên nhóm được kiểm tra trước resolve recipient/duplicate/concept: ASSIGNMENT_GROUP_LABEL_INVALID, 422, `/groupLabel`. Lớp không tồn tại hoặc ngoài tenant trả ASSIGNMENT_CLASSROOM_NOT_FOUND, 404, `/classroomId`.

Các writer được hỗ trợ khóa hàng assessment, nên lỗi unique sau flush chỉ là lớp bảo vệ cuối trước writer bên ngoài. Transaction đã lỗi không được truy vấn lại; fallback 409 bảo thủ trả tất cả candidate enrollment ID/index (có thể gồm người chưa trùng), không trả 500. Client cần tải lại trước khi chọn lại đối tượng. Kiểm tra trùng thông thường trả chính xác người trùng.

GET danh sách batch-load recipient/concept; kiểm tra quyền và tải enrollment một lần mỗi lớp, rồi loại những người đã nhận assessment bằng một truy vấn chung. Classroom port chỉ kiểm tra CLASSROOM_READ; quyền assessment ở AssessmentAuthorization. classroomStatus là lookup tenant-scoped nội bộ, caller phải kiểm tra quyền trước.


TM-60/61 lấy studentId từ tài khoản xác thực và yêu cầu tài khoản hoạt động với membership STUDENT hiện hành trong tenant của request. TM-60 dùng ASSESSMENT_READ, còn TM-61 dùng ASSESSMENT_TAKE. `AssignmentEligibility` là lookup theo tài khoản xuyên workspace. Workspace nguồn thuộc assignment. Học sinh phải là recipient tường minh và còn ghi danh trong đúng lớp thuộc workspace nguồn. Header tenant xác định membership của request. Xem [Bài được giao cho học sinh](student-assignments.md) và [Bắt đầu và đọc lượt làm bài](attempt-start.md).

Request có targetType/kind ngoài enum được từ chối ngay khi đọc JSON: 400 INVALID_REQUEST, không có pointer từng field. SUPPLEMENTARY + CLASSROOM trả 422 ASSIGNMENT_TARGET_INVALID (/targetType); STANDARD có concept hoặc xác nhận trả 422 ASSIGNMENT_CONCEPTS_NOT_ALLOWED (/conceptIds).

## Giao diện teacher-web

Panel "Giao bài" (`apps/teacher-web/src/features/assignments`) nằm ngay dưới panel phát hành ở `/assessments`. Chưa có bản phát hành thì panel chỉ nhắc phát hành trước. Form chọn lớp ACTIVE, đối tượng (Cả lớp / Nhóm có tên / Từng học sinh), danh sách học sinh ACTIVE lấy qua API roster, khung giờ điền sẵn theo bản phát hành (hiển thị Asia/Ho_Chi_Minh, gửi ISO UTC). UUID assignment do client tạo, giữ nguyên khi thử lại cùng dữ liệu và đổi khi sửa form. Lỗi 409/422 có pointer `/enrollmentIds/i` được đánh dấu trên đúng dòng học sinh. Assignment CLASSROOM có `lateJoinerEnrollmentIds` hiện cảnh báo và nút "Giao bài bổ sung": nút chỉ điền sẵn form (STUDENTS, SUPPLEMENTARY), giáo viên vẫn phải chọn concept, tick xác nhận và bấm xác nhận giao. Người chỉ có quyền xem (REVIEWER) thấy danh sách, không thấy form.

## TM-138 Diagnostic tùy chọn cho học sinh vào muộn

Tham gia lớp không tạo assignment hay sự kiện `assessment.assigned`. Học sinh mới và học sinh
vào muộn vẫn có thể xem và bắt đầu bài `STANDARD` được giao hợp lệ. Trạng thái nghiệp vụ NEW
biểu thị chưa có bằng chứng. Điều kiện tham gia lớp và làm bài chung dựa trên quyền, enrollment,
người nhận và thời gian mở bài.

API 0.70.0 kiểm tra độ phủ cho mọi lần giao mới có `kind=SUPPLEMENTARY`, với mọi loại đề.
Mỗi câu được đối chiếu theo phiên bản ghim trong publication. Nếu không câu nào thuộc concept
đã xác nhận, API trả 422 `ASSIGNMENT_DIAGNOSTIC_SCOPE_UNCOVERED` tại `/conceptIds` với thông điệp
“Đề đã chọn không có câu hỏi nào thuộc các concept đã xác nhận. Hãy chọn đề khác hoặc điều chỉnh phạm vi.”
Lỗi xảy ra trước khi ghi assignment, người nhận, concept hoặc outbox. Phủ một phần và có câu
ngoài phạm vi vẫn được giao với 201. Gửi lại đúng payload của assignment đã chấp nhận trả 200
theo quy tắc replay hiện hành.

`GET /assessments/{assessmentId}/assignments/{assignmentId}/diagnostic-scope` cần membership
đang hoạt động, quyền `ASSESSMENT_MANAGE` hoặc `ASSESSMENT_REVIEW`, và `CLASSROOM_READ` tại lớp.
`STANDARD`, assignment sai assessment và assignment khác workspace đều trả 404
`ASSIGNMENT_NOT_FOUND` với người gọi có quyền đọc trong workspace của request.

Response trả người và thời điểm xác nhận theo UTC, số người nhận, tổng số câu trong publication,
số câu không gắn với bất kỳ concept đã xác nhận nào và số câu cho từng concept. Một câu gắn
nhiều concept được tính một lần cho mỗi concept khớp. `concepts` và `uncoveredConceptIds` giữ thứ tự
giáo viên đã xác nhận. Concept mất quyền hiển thị vẫn có ID và số câu, với các nhãn trả `null`.
Response chỉ công bố số lượng người nhận. Dữ liệu sử dụng các bảng assignment và snapshot hiện có.

Teacher-web tải phạm vi khi người dùng mở “Xem phạm vi kiểm tra” trên một lần giao bổ sung.
Concept chưa có câu hỏi có chip cảnh báo, số câu ngoài phạm vi hiện khi lớn hơn 0. Có thể mở
trực tiếp một lần giao bổ sung bằng `/assessments?assessmentId=<id>&diagnosticScope=<assignmentId>`.
Liên kết vẫn dùng quyền và workspace hiện hành của người xem.

### Chờ triển khai

**TM-138b: Baseline theo phạm vi và gợi ý ôn tập sau Diagnostic** phụ thuộc TM-66 (nộp bài),
TM-67 (chấm điểm) và TM-76 (mô hình dữ liệu). Việc gán maturity chờ quyết định D13.

- Với từng concept đã xác nhận, hiển thị số câu đúng trên tổng số câu đã chấm thuộc concept đó,
  ví dụ “3/4 câu đúng”. Luôn hiển thị cỡ mẫu. Câu ngoài phạm vi không được tính. Concept có 0 câu
  hiện “Chưa có dữ liệu”. Không dùng tỷ lệ phần trăm, điểm tổng hợp, cỡ mẫu tối thiểu hay trạng thái
  maturity khi D13 chưa chốt.
- Gắn nhãn “Nên ôn lại” cho concept có ít nhất một câu sai hoặc bỏ trống. Giữ thứ tự giáo viên xác
  nhận và kèm câu “Kết quả dựa trên một bài ngắn, chỉ mang tính tham khảo.” Khi D13 được chốt,
  chuyển quy tắc sang cấu hình policy.
- Điều kiện cá nhân hóa theo concept đủ bằng chứng thuộc TM-95/TM-96 và theo D13. Khi thiếu bằng
  chứng, hệ thống dùng bài chung.
