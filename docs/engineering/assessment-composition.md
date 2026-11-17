# Soạn đề bằng chọn câu thủ công (TM-55)

Giáo viên lưu cấu hình đề, tìm câu Sẵn sàng trong ngân hàng, thêm/bỏ/đổi thứ tự,
chỉnh điểm và xem trước theo góc nhìn học sinh. Tổng số câu, điểm và thời gian dự kiến
cập nhật ngay trên bản nháp; chỉ nút lưu mới ghi danh sách lên server.

## Contract và quy tắc

- `GET /assessments/{assessmentId}/items`: danh sách thứ tự, revision, điểm,
  `itemsVersion`, tổng số câu/điểm/thời gian và preview không chứa đáp án.
- `PUT` cùng URL: `{expectedItemsVersion, items: [{questionId, questionVersion, points}]}`.
  Thứ tự mảng là position, bắt đầu từ 1. Thay cả danh sách trong một transaction.
- Tối đa 200 câu; mặc định 1 điểm, từ 0,01 đến 100 điểm/câu, tối đa 2 chữ số thập phân.
  Không có tổng điểm cố định hoặc điểm thành phần theo phương án.
- Quyết định người yêu cầu cho TM-55: mỗi questionId xuất hiện tối đa một lần trong đề,
  kể cả khác revision. FR-AS-05 (exposure, khoảng tái sử dụng…) thuộc story tiếp nối.
- Lưu thành công trả 200 và tăng version. Replay ngay với cùng payload/version trước
  trả 200, không tăng version. Stale write trả 409 `ASSESSMENT_ITEMS_VERSION_CONFLICT`.
  UI giữ bản đang sửa và cho tải lại; tải lại thay bản đang sửa bằng dữ liệu server.
- Thêm reference mới đòi hỏi revision hiện tại và phân phối được (PRIVATE READY hoặc câu chia sẻ APPROVED); câu đã có giữ revision phân phối được
  cũ khi chỉnh điểm/thứ tự. `latestQuestionVersion` giúp nhận biết revision mới hơn.

## Eligibility và bảo mật

Mọi request kiểm tra tenant, membership ACTIVE và quyền hiện hành trong database.
Đọc danh sách cần `ASSESSMENT_MANAGE` hoặc `ASSESSMENT_REVIEW`; lưu cần
`ASSESSMENT_MANAGE` và `CONTENT_READ`. Tiếp tục dùng quy tắc TM-57: mọi người
có quyền quản lý trong workspace được sửa, không giới hạn theo creator.

Questionbank cung cấp public application port chỉ đọc; assessment dùng adapter,
không đọc repository/table nội bộ của questionbank. Cả current và revision phải
đọc được bởi actor; chia sẻ current không làm lộ lịch sử PRIVATE.

| Eligibility | Khi lưu | Ý nghĩa |
| --- | --- | --- |
| ELIGIBLE | Cho phép | Revision phân phối được, cấu hình đáp án hợp lệ, có quyền đọc |
| NOT_FOUND | 422 ASSESSMENT_ITEM_NOT_FOUND | Không tồn tại, khác tenant hoặc PRIVATE của người khác |
| NOT_READY | 422 ASSESSMENT_ITEM_NOT_READY | Revision chưa sẵn sàng phân phối hoặc cấu hình đáp án sai |
| LICENSE_REQUIRED | 422 ASSESSMENT_ITEM_LICENSE_REQUIRED | Current hoặc revision LICENSED; chưa có module entitlement |
| VERSION_OUTDATED | 422 ASSESSMENT_ITEM_VERSION_OUTDATED | Reference mới không phải current |

Lỗi dùng JSON Pointer `/items/N/questionId` hoặc `/items/N/questionVersion`.
Câu trùng trả 422 `ASSESSMENT_ITEM_DUPLICATE`. Assessment khác tenant trả 404.
GET vẫn trả count/points của câu không đọc được nhưng `question=null`. Người đọc
không có CONTENT_READ nhận toàn bộ preview null; không truy cập nội dung ngân hàng.
Preview không chứa `correct`, `shortAnswer`, `gradingGuide`.

## Lưu trữ và ranh giới

Migration `V202610290005` thêm `assessments.items_version` và bảng
`assessment.assessment_items`, tách danh sách mutable khỏi policy snapshot bất biến.
Khóa dòng assessment tuần tự hóa PUT; cập nhật version có điều kiện, native DELETE
chạy trước khi insert danh sách mới để tránh Hibernate insert-before-delete làm lỗi
unique position/questionId. Tất cả query lọc workspace. Không có FK xuyên context.

TM-56 xử lý [blueprint](assessment-blueprint.md). Đề PUBLISHED vẫn sửa working copy theo [TM-58](assessment-publication.md). TM-58 xử lý
validate/publish, pinning và quyền snapshot; TM-55 không sửa publication hoặc AssessmentAccessVerifier. TM-58
cần xử lý câu đã có revision mới trước publish. TM-156+ cần nối entitlement thay
cho việc luôn từ chối LICENSED. Resolver hiện đọc từng câu/revision, tối đa 200 câu.

## Kiểm tra thủ công

Tại `/assessments`, đăng nhập giáo viên, lưu policy, tìm và thêm ít nhất ba câu Ready;
đổi điểm/thứ tự, bỏ câu, hoàn tác và lưu. Kiểm tra preview theo thứ tự và không lộ đáp án.
Dùng tab khác sửa nội dung hoặc lưu trữ câu trước khi lưu đề để thấy lỗi từng dòng; hai tab lưu
đồng thời để kiểm tra 409 và tải lại. Kiểm tra REVIEWER chỉ đọc, thiếu CONTENT_READ,
license/PRIVATE và tenant khác. Chụp trạng thái rỗng, tìm kiếm, ba câu, lỗi, preview
và read-only ở 360×800 và 1280×800, lưu PNG dưới `.ui-evidence/`.

## Tích hợp develop (TM-49 / TM-54)

Contract bổ sung có version 0.24.0, giữ URL /api/v1. Migration danh sách dùng
V202610290005 để không trùng migration email verification đã có trên develop.
Câu phân phối được theo Question.distributable(): PRIVATE READY hoặc
ORGANIZATION/PLATFORM APPROVED. Picker cho chọn hai trạng thái này, không cho
chọn DRAFT/REVIEW/ARCHIVED. Đề PUBLISHED vẫn sửa working copy; publication cũ bất biến theo [TM-58](assessment-publication.md).
GET dùng snapshot đọc nhất quán; câu lịch sử PRIVATE vẫn phải có quyền đọc riêng.

Quy tắc phát hành, revision và bàn giao downstream: [Phát hành đề TM-58](assessment-publication.md). PUBLISHED là working copy có thể sửa; publication cũ giữ nguyên.
