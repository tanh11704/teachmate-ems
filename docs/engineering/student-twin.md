# Hồ sơ tiến triển học sinh (TM-76)

`GET /api/v1/classrooms/{classroomId}/enrollments/{enrollmentId}/student-twin` trả hồ sơ theo concept trong envelope API chung. Gửi Bearer token và `X-Tenant-Id`. Tài khoản phải hoạt động, có `LEARNER_ANALYTICS_READ` trong workspace và có quyền đọc lớp. Giáo viên và quản lý tổ chức dùng quyền đọc lớp hiện hành. Reviewer có quyền đọc lớp qua bản ghi cộng tác đang hoạt động được phép đọc qua cổng riêng của Student Twin. Danh sách học sinh, nhóm và cộng tác viên tiếp tục dùng cổng đọc lớp chung. Học sinh và phụ huynh nhận 403. Ghi danh đang học, đã rời lớp hoặc đã bị gỡ đều giữ lịch sử. Hồ sơ chỉ chứa bằng chứng của lần giao bài trong đúng lớp.

Trong portal giáo viên, mở **Lớp học → Chi tiết lớp → Học sinh → Hồ sơ tiến triển**. Các lượt ghi danh cũ nằm trong mục **Đã rời / đã gỡ**.

## Chuỗi bằng chứng và trạng thái

- Consumer đọc khóa định danh từ `attempt.scored` và lấy điểm từ dữ liệu đã lưu. Concept được lấy từ phiên bản câu hỏi đã ghim khi phát hành. Câu có nhiều concept đóng góp cho từng concept. Bài dùng câu hỏi cũ chưa được gắn concept có thể thiếu bằng chứng.
- QUIZ, HOMEWORK, MOCK, DIAGNOSTIC và DRILL áp dụng cùng quy tắc chất lượng. Diagnostic tùy chọn. Phần nhận diện riêng Common Benchmark của AC3 chờ TM-95 / FR-AS-04. Benchmark giao dưới loại MOCK hoặc QUIZ vẫn đóng góp theo loại bài đó.
- Mỗi bản điểm lưu nguồn và lần giao bài, thời điểm nộp, số câu, số câu đã trả lời, bỏ trống và chờ chấm tay, điểm đạt, điểm tối đa và phiên bản policy. Số câu đã trả lời và bỏ trống dựa trên dữ liệu bài nộp. Câu tự luận bỏ trống vẫn có thể ở trạng thái chờ chấm theo bộ chấm điểm. Điểm từng phần giữ nguyên. Với bằng chứng còn chờ chấm, điểm và mẫu số chỉ dựa trên câu đã có điểm. Nếu toàn bộ câu đang chờ chấm, điểm đạt là 0 và mẫu số là tổng điểm tối đa có thể đạt.
- Chỉ bản điểm có version cao nhất đã được ghi nhận của mỗi lượt làm có thể đóng góp, với chất lượng `VALID` khi toàn bộ bài đã chấm và concept không còn câu chờ chấm. Với policy hiện tại, câu bỏ trống đã chấm được tính vào số câu hợp lệ, giữ điểm tối đa và đóng góp 0 điểm đạt. Một bài bỏ trống toàn bộ vẫn tính là một lượt hợp lệ khi bản điểm đã chấm xong và concept không còn câu chờ chấm. Các phiên bản cũ vẫn hiện trong lịch sử bằng chứng. TM-76 hỗ trợ tiếp nhận phiên bản mới qua đối soát, còn luồng phát sự kiện chấm lại/chấm tay thuộc story sau.
- `NEW` biểu thị chưa có bằng chứng hợp lệ. Concept đã có bằng chứng trong lớp nhưng học sinh chưa làm hiện `NEW` với chuỗi bằng chứng trống. `INSUFFICIENT_DATA` biểu thị đã có tín hiệu nhưng chưa đạt điều kiện của policy. Một bài ngắn điểm thấp chỉ là tín hiệu để xem xét.
- Khi đủ ngưỡng, `EMERGING` và `ESTABLISHED` có ước lượng bằng tổng điểm đạt chia tổng điểm tối đa của bằng chứng hợp lệ trong cửa sổ thời gian. API dùng policy hiện tại và thời điểm truy vấn để áp dụng cửa sổ. `asOf` của hồ sơ là lần mới nhất hệ thống ghi trạng thái. Lịch sử đã lưu giữ phiên bản policy và thời điểm tính trạng thái.

API trả toàn bộ `evidence` và `history` của từng concept, gồm cả bản điểm cũ. Kích thước phản hồi tăng cùng số bài, số phiên bản điểm và số revision. Trước khi TM-79 dựa vào hợp đồng này, cần thống nhất phân trang hoặc giới hạn mặc định và đường đọc lịch sử đầy đủ. Các chỉ số tóm tắt vẫn cần tính trên toàn bộ bằng chứng đủ điều kiện.

## Cấu hình và vận hành

D13 cần PO và Research chốt cả ngưỡng và quy tắc tính dữ liệu bỏ trống. Cần quyết định câu bỏ trống đã chấm có đóng góp vào cỡ mẫu và mẫu số mastery hay không, và bài bỏ trống toàn bộ có được tính là một lượt hợp lệ hay không. Mặc định `d13-unconfigured` trả `policy.configured=false`, chỉ dùng `NEW` và `INSUFFICIENT_DATA` cho trạng thái hiện tại, với `masteryEstimate=null`. Panel hiển thị thông tin D13 khi `policy.configured=false` và ẩn phần trăm mastery khi API trả `masteryEstimate=null`.

Để triển khai một policy được phê duyệt, đặt phiên bản mới bằng `STUDENT_TWIN_POLICY_VERSION` và cấu hình cả nhóm biến dưới đây. Ứng dụng từ chối khởi động khi thiếu một ngưỡng hoặc khi giá trị vi phạm thứ tự và miền hợp lệ.

| Biến | Ý nghĩa |
| --- | --- |
| `STUDENT_TWIN_EMERGING_MIN_ATTEMPTS` | Số lượt hợp lệ khác nhau, tối thiểu hai |
| `STUDENT_TWIN_EMERGING_MIN_VALID_ITEMS` | Số câu hợp lệ, phải dương |
| `STUDENT_TWIN_ESTABLISHED_MIN_ATTEMPTS` | Số lượt hợp lệ khác nhau, ít nhất bằng ngưỡng EMERGING |
| `STUDENT_TWIN_ESTABLISHED_MIN_VALID_ITEMS` | Số câu hợp lệ, ít nhất bằng ngưỡng EMERGING |
| `STUDENT_TWIN_MAX_EVIDENCE_AGE` | Tuổi tối đa của bằng chứng, dùng duration dương |

Consumer `student-twin-v1` chạy khi `KAFKA_PUBLISHER_ENABLED=true`. Bật `STUDENT_TWIN_RECONCILIATION_ENABLED=true` để bổ sung dữ liệu điểm hiện có, cập nhật trạng thái khi bằng chứng hết hạn và ghi revision cho policy mới. Lịch chạy lấy từ `STUDENT_TWIN_RECONCILIATION_CRON`. Mỗi lần chạy duyệt điểm theo khóa phân trang và xử lý từng lượt trong một transaction. Lỗi của một lượt được ghi log sau khi rollback và job tiếp tục với lượt kế tiếp. Job duyệt lại từ đầu ở kỳ sau để thử lại lỗi, phát hiện thay đổi policy và cập nhật trạng thái hết hạn. Chi phí đọc snapshot tăng cùng lịch sử điểm. Nếu cần tối ưu, tách việc quét bản điểm mới khỏi tác vụ cập nhật trạng thái hết hạn và đổi policy. Consumer Kafka ghi log và bỏ qua snapshot đã xác định là thiếu, đồng thời tiếp tục retry khi gặp lỗi hạ tầng. Hai luồng có thể chạy đồng thời. Khóa theo học sinh trong lớp tuần tự hóa ghi bằng chứng và revision. Khi đổi policy, nên chạy một lượt đối soát trên toàn bộ dữ liệu. Lịch sử cũ được giữ nguyên.

Luồng làm bài và chấm điểm tiếp tục hoạt động độc lập với Kafka và Analytics. Nếu cả Kafka và đối soát đều tắt, bằng chứng mới sẽ chưa xuất hiện trong hồ sơ.
