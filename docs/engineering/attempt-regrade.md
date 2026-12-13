# Phản hồi câu hỏi và chấm lại (TM-143)

## API

Các API dùng envelope và lỗi Problem Details chung. Hợp đồng, trường dữ liệu và ví dụ nằm trong [OpenAPI](../../contracts/openapi/openapi-skeleton.yaml) và [bộ ví dụ REST](../../contracts/examples/openapi-contract-cases.yaml).

| Đối tượng | Phương thức và đường dẫn | Hành vi |
| --- | --- | --- |
| Học sinh | `POST /attempts/{attemptId}/questions/{questionId}/feedback` | Gửi `category` và `comment` cho câu thuộc bài đã nộp của mình. Cần đồng ý xử lý dữ liệu của người giám hộ. API nhận phản hồi ngay cả khi kết quả đang khóa. |
| Học sinh | `GET /attempts/{attemptId}/question-feedback` | Đọc `feedback[]` và trạng thái của các phản hồi đã gửi. |
| Giáo viên | `GET …/question-feedback` | Đọc `feedback[]` theo lần giao bài, có vị trí câu và tên học sinh. |
| Giáo viên | `POST …/question-feedback/{feedbackId}/dismissal` | Bỏ qua phản hồi mở, lưu audit. Có thể gửi `note` tối đa 500 ký tự. Phản hồi đã đóng trả 409 `QUESTION_FEEDBACK_CLOSED`. |
| Giáo viên | `POST …/regrade-previews` | Gửi `questionId` và `correctedVersion`. Trả đáp án ghim, đáp án mới và điểm dự kiến theo bài nộp. Xem trước chỉ đọc dữ liệu. |
| Giáo viên | `POST …/regrades` | Cùng dữ liệu với xem trước, thêm `reason` dài 1–500 ký tự sau khi bỏ khoảng trắng hai đầu. Trả 201 với số bài đổi và số bài giữ nguyên. |
| Giáo viên | `GET …/regrades` | Trả `regrades[]` gồm biên nhận, tên người thực hiện và các thay đổi điểm. |

Tiền tố cho các đường dẫn giáo viên là `/assessments/{assessmentId}/assignments/{assignmentId}`. Cả hai thao tác đọc cần `ASSESSMENT_REVIEW` hoặc `ASSESSMENT_MANAGE` cùng quyền đọc lớp. Ba thao tác ghi hoặc xem trước cần `ASSESSMENT_MANAGE` cùng quyền đọc lớp. Xem trước và thực hiện chấm lại kiểm tra `CONTENT_READ` và khả năng đọc đúng phiên bản đích. Phiên bản riêng tư ngoài quyền đọc trả 404. Phiên bản không tồn tại của câu mà giáo viên được đọc, hoặc phiên bản đích không mới hơn bản ghim, trả 422 `REGRADE_VERSION_INVALID`. Bản sửa phải cùng loại và giữ nguyên tập mã phương án hoặc mệnh đề. Chấm lại tự động áp dụng cho trắc nghiệm, đúng/sai và trả lời ngắn.

Giao diện học sinh đặt nút gửi trên từng câu ở trang kết quả khi mức chi tiết là `SCORE_AND_CORRECTNESS` hoặc `FULL_EXPLANATION`. Các loại phản hồi là `WRONG_ANSWER_KEY` (Đáp án có thể sai), `UNCLEAR_CONTENT` (Đề không rõ ràng), `CONTENT_ERROR` (Lỗi nội dung/chính tả) và `OTHER` (Khác). Nội dung được bỏ khoảng trắng ở hai đầu, cần dài 1–1000 ký tự. Ràng buộc duy nhất theo workspace, bài làm và câu hỏi. Gửi lại cùng loại và nội dung trả 200 với phản hồi hiện có. Gửi khác trả 409 `QUESTION_FEEDBACK_ALREADY_SUBMITTED`.

## Phiên bản và phạm vi chấm lại

Giáo viên sửa đáp án trong Ngân hàng câu hỏi để tạo phiên bản mới, rồi dùng số phiên bản đó để xem trước và xác nhận chấm lại.

Ba migration mới tạo `questionbank.question_publication_corrections`, `attempt.regrades`, `attempt.regrade_changes`, `attempt.question_feedback`, thêm `attempt_item_results.key_version` và cho phép thông báo `RESULT`. Bản phát hành, phiên bản điểm cũ và các dòng kết quả từng câu cũ đều bất biến. `question_version` giữ phiên bản đã ghim. `key_version` ghi phiên bản đáp án dùng để chấm. Giá trị NULL trong cơ sở dữ liệu tương đương phiên bản đã ghim. Kết quả học sinh giữ nội dung và phương án từ bản ghim. Khi được phép xem đáp án, API hiển thị đáp án theo khóa đã dùng cho dòng kết quả đó.

Chấm lại chạy trong một giao dịch cho lần giao bài đang chọn. Dịch vụ chấm lại câu từ câu trả lời lưu trong phiên bản điểm trước. Nếu kết quả và điểm câu giữ nguyên hoặc bài đã dùng khóa bằng hoặc mới hơn phiên bản đích, dịch vụ giữ phiên bản điểm hiện hành. Khi có thay đổi, dịch vụ ghi thêm phiên bản điểm tiếp theo, lưu điểm và trạng thái trước/sau, cập nhật thống kê câu hỏi và ghi audit `ATTEMPT_REGRADED` một lần cho đợt chấm lại. Các phản hồi đang mở của câu trong lần giao bài chuyển sang `RESOLVED` với mã đợt chấm lại. Khóa duy nhất theo workspace, lần giao, câu và phiên bản đích đảm bảo gửi lại cùng yêu cầu trả 200 với biên nhận ban đầu.

Đáp án đã sửa sẽ dùng để chấm các bài nộp mới ở mọi lớp được giao đề này. Các bài đã nộp ở lớp khác cần giáo viên phụ trách lớp đó chấm lại. Giáo viên lớp khác có thể chọn cùng phiên bản và nhập lý do để chấm lại lớp mình. Giao dịch nộp bài dùng khóa chia sẻ theo đề phát hành. Giao dịch chấm lại lấy khóa độc quyền cùng khóa dòng bài làm. Bài nộp đồng thời hoàn tất trước khi chấm lại lấy danh sách, hoặc chờ đến khi bản sửa đã có hiệu lực.

## Sự kiện và thông báo

- `attempt.regraded` v1 đi qua outbox, một sự kiện cho mỗi phiên bản điểm thêm mới. Payload chứa mã tham chiếu, điểm, trạng thái, phiên bản và lý do của giáo viên. Giáo viên cần tránh đưa dữ liệu cá nhân vào lý do.
- `question.feedback.submitted` sẽ được phát sau khi có consumer. Payload dự kiến chỉ gồm `attemptId`, `questionId`, `category` và `feedbackId`. Nội dung tự do nằm trong bảng phản hồi.
- Khi tổng điểm thay đổi và kết quả trước đó đã xem được theo chính sách công bố, giao dịch ghi tối đa một thông báo `RESULT` cho bản sửa điểm đó. Hộp thư tôn trọng tùy chọn hiển thị trong ứng dụng. Các thông báo này có `email_status = SKIPPED` kể cả khi học sinh bật email. Gửi email `RESULT` là phần mở rộng sau.
- Nếu cổng công bố đang khóa, học sinh thấy điểm mới ngay khi kết quả mở. Dịch vụ không tạo hay xếp hàng thông báo trong trường hợp đó. `regradedAt` chỉ xuất hiện trong kết quả đã mở khi phiên bản điểm lớn hơn 1.
- Thông báo chỉ chứa tiêu đề và nội dung cố định. Việc chấm lại đồng thời cho nhiều lớp và cảnh báo ở các lớp dùng chung đề sẽ được xem xét sau.

## Kiểm thử

`QuestionFeedbackApiTests` kiểm tra báo lỗi, gửi lại, xác thực đầu vào, quyền và trạng thái. `AttemptRegradeApiTests` kiểm tra xem trước, sửa đáp án, tuần tự hóa với lượt nộp, thông báo và lịch sử. `AttemptMigrationTests` kiểm tra các ràng buộc lưu vết. Các kiểm thử API và migration dùng PostgreSQL qua Testcontainers.
