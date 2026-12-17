# Phân tích câu hỏi sau kỳ thi (TM-144)

Giáo viên mở **Bài đánh giá → Chọn đề đã phát hành → Phân tích câu hỏi**. Liên kết trên màn hình cấu hình mở bản phát hành mới nhất. URL báo cáo chứa ID bản phát hành, nên liên kết đã lưu tiếp tục mở đúng bản cũ sau khi phát hành lại.

Nút **Về bài đánh giá** mở lại cấu hình của đề qua `/assessments?assessmentId=…`.
Lịch sử bản phát hành có thể được bổ sung trong một lượt phát triển riêng.

## Hợp đồng và phạm vi dữ liệu

- `GET /api/v1/assessments/{assessmentId}/publications/{publicationId}/item-analysis`
  (`getAssessmentItemAnalysis`). API yêu cầu membership đang hoạt động, quyền
  `LEARNER_ANALYTICS_READ` và một trong hai quyền `ASSESSMENT_MANAGE` hoặc
  `ASSESSMENT_REVIEW`. Kiểm tra lại hiệu lực quyền tại application service. Đề
  hoặc bản phát hành khác workspace trả 404.
- `NOT_CONNECTED` trả 200 và metadata bản phát hành, với `statistics` và
  `blueprintCoverage` bằng null. Teacher-web hiển thị “Chưa có dữ liệu chấm để
  phân tích”. Khi `CONNECTED` nhưng chưa có lượt hợp lệ, UI hiển thị trạng thái
  trống riêng và ma trận đã ghim nếu có.
- Mỗi dòng báo cáo hiển thị số thứ tự trong bản phát hành, phiên bản câu đã ghim
  và nội dung của phiên bản đó khi mở chi tiết. Các lựa chọn trong phân bố theo
  khóa trong bản phát hành, độc lập với thứ tự đã xáo trộn trong lượt làm bài.
  Nếu thiếu nội dung đã ghim của bất kỳ câu nào, báo cáo trả 404 cho toàn bản
  phát hành để tránh tính độ phân biệt trên một đề thiếu câu.
- Độ phủ đối chiếu số câu đã phát hành với số câu yêu cầu theo từng ô
  concept × mức nhận thức, lấy từ lượt sinh đề bất biến đã ghim vào publication.
  Bản phát hành không ghim lượt sinh trả coverage bằng null. Sửa ma trận nháp
  không đổi độ phủ lịch sử.

## Cách tính

- Mẫu là lượt làm bài có kết quả cuối hợp lệ, có điểm trong đoạn từ 0 đến điểm
  tối đa, và khớp phiên bản câu đã phát hành. Cỡ mẫu toàn đề đếm lượt riêng
  biệt có ít nhất một kết quả hợp lệ. Cỡ mẫu từng câu có thể khác nhau.
- Mỗi cặp lượt làm bài và câu dùng phiên bản điểm cao nhất trong dữ liệu đã
  chốt. Bản điểm mới đánh dấu không hợp lệ sẽ loại cặp đó khỏi mẫu. Bản trùng
  được tính một lần. Hai bản khác nhau cùng số phiên bản bị loại khỏi mẫu.
- Độ khó thực nghiệm là tỷ lệ mẫu đúng hoàn toàn. Dùng ngưỡng hiện hành của
  `teachmate.question.statistics.min-sample-size` (mặc định 30). Dưới ngưỡng
  báo cáo vẫn có cỡ mẫu và số lượt chọn mô tả, với tỷ lệ đúng và hệ số phân
  biệt để trống.
- Độ phân biệt là tương quan Pearson giữa điểm câu và tổng điểm các câu còn
  lại. Chỉ dùng lượt có đủ kết quả hợp lệ cho toàn bộ câu trong bản phát hành.
  Ví dụ, nếu một câu tự luận còn chờ chấm, lượt đó vẫn góp vào cỡ mẫu của
  các câu đã chốt nhưng bị loại khỏi mẫu tính độ phân biệt của mọi câu.
  Vì vậy, cỡ mẫu tính hệ số có thể nhỏ hơn cỡ mẫu từng câu hoặc toàn đề.
  Đề chỉ có một câu, mẫu ghép nhỏ, điểm
  thiếu biến thiên hoặc tỷ lệ đúng bằng 0% / 100% đều có cờ và không có hệ số.
  Mức tin cậy mô tả điều kiện dữ liệu để giáo viên tự diễn giải chỉ số.
- Trắc nghiệm đếm từng phương án đã ghim, bao gồm phương án có 0 lượt, lượt
  bỏ trống và lựa chọn không khớp. Đúng/sai đếm từng mệnh đề theo lựa chọn
  Đúng, Sai hoặc bỏ trống. Câu không có phương án định sẵn không có phân bố.
- API tổng hợp cho giáo viên không có khóa chấm, nội dung trả lời tự do, đáp
  án đúng, phiên bản điểm cá nhân hay định danh lượt làm bài. API học sinh
  giữ nguyên chính sách công bố kết quả.
  Quyền phân tích đề cho phép xem phân bố lựa chọn. Việc xem đáp án tiếp tục
  theo quyền của nguồn câu hỏi, kể cả khi bản phát hành ghim câu hỏi riêng tư.

## Nối nguồn thật từ TM-67

`AttemptItemResponseSource` đọc điểm chính thức của TM-67 qua cổng công khai
`FinalizedItemResults` của module `attempt`. Báo cáo mặc định trả `CONNECTED`,
kể cả khi bản phát hành chưa có lượt làm đã chấm. `UnavailableItemResponseSource`
phục vụ trường hợp dự phòng và trả `NOT_CONNECTED`. [TM-207](https://tanh11704.atlassian.net/browse/TM-207)

Cổng đọc giới hạn theo `workspaceId`, `assessmentId` và `publicationId`. Cổng
trả phiên bản điểm mới nhất của mỗi lượt đã nộp, gồm các mục không đủ điều
kiện để bản cũ không còn góp vào mẫu. Khóa phiên bản câu là cặp `questionId`
và `questionVersion`. Lựa chọn trắc nghiệm và mệnh đề dùng khóa từ bản phát
hành đã ghim. Quy tắc eligibility, consent `LEARNING_ANALYTICS` và dữ liệu
được phép trả về được mô tả trong [Chấm điểm bài làm](attempt-scoring.md#nguồn-dữ-liệu-phân-tích-câu-hỏi-tm-207).

Tích hợp đọc trực tiếp qua cổng application, không dùng event. Hợp đồng
`attempt.question-result-finalized` và `attempt.scored` giữ nguyên.

## Kiểm tra khi review

- Với cấu hình mặc định, mở báo cáo sau khi một học sinh nộp bài và được
  chấm. Kiểm tra `CONNECTED`, cỡ mẫu và phân bố lựa chọn. Phát hành lại đề
  và kiểm tra báo cáo của bản mới có mẫu rỗng, còn URL bản cũ giữ dữ liệu đã chấm.
- Mở chi tiết bằng bàn phím và đối chiếu phiên bản câu. Tải lại URL bản cũ
  sau khi chỉnh ma trận nháp. Kiểm tra mẫu nhỏ, tỷ lệ đúng cực đoan, workspace
  khác và tài khoản học sinh.
