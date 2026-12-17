# Chấm tự động và xem kết quả bài làm (TM-67)

Khi học sinh nộp bài, backend chấm theo phiên bản câu hỏi và điểm tối đa đã ghim trong snapshot của lượt làm. Quyền làm bài, quyền sở hữu lượt làm và điều kiện consent được kiểm tra trước khi ghi. Biên nhận, phiên bản điểm, lịch sử câu hỏi và sự kiện outbox được ghi trong cùng giao dịch. Gửi lại cùng yêu cầu nộp trả biên nhận cũ cùng thời điểm nộp ban đầu.

## Quy tắc công bố AUTO_V1

- **Trắc nghiệm.** Chọn đúng khóa đáp án thì được toàn bộ điểm câu, chọn sai thì được 0 điểm.
- **Đúng/sai.** Đối chiếu từng ý A–D. Ý bỏ trống hoặc không có trong khóa đáp án được tính là sai. Nhân điểm tối đa của câu với tỷ lệ trong bảng và làm tròn HALF_UP đến hai chữ số thập phân.
- **Trả lời ngắn.** Chuẩn Unicode NFKC, xóa khoảng trắng Unicode ở cả hai đầu và bên trong, rồi chuyển sang chữ thường theo Locale.ROOT. Toàn bộ kết quả phải khớp mẫu `-?\d+(,\d+)?`. Bỏ số 0 dư, chuyển `-0` thành `0` và giữ dấu phẩy thập phân. So sánh kết quả này với dạng chuẩn hóa của đáp án. Ví dụ ` 1,50 ` và `1,5` bằng nhau, `05` và `5` bằng nhau. Giá trị không chuẩn hóa an toàn như `1,`, `-` hoặc `,` chờ chấm tay.
- **Bỏ trống.** Câu khách quan chưa lưu câu trả lời hoặc đã xóa câu trả lời có trạng thái `UNANSWERED` và được 0 điểm.
- **Tự luận.** Luôn ở trạng thái `PENDING_MANUAL_REVIEW`. Điểm từng câu để trống cho đến khi có kết quả chấm tay.

| Số ý đúng | Tỷ lệ điểm tối đa | Kết quả khi đã trả lời ít nhất một ý |
| --- | --- | --- |
| 0 | 0% | `INCORRECT` |
| 1 | 10% | `PARTIALLY_CORRECT` |
| 2 | 25% | `PARTIALLY_CORRECT` |
| 3 | 50% | `PARTIALLY_CORRECT` |
| 4 | 100% | `CORRECT` |

Backend lưu câu trả lời gốc từ bản autosave cuối cùng và lưu riêng dạng chuẩn hóa của trả lời ngắn khi hợp lệ. Điểm tự động là tổng điểm đã xác định, còn điểm tối đa gồm cả câu đang chờ chấm. Chỉ lượt có toàn bộ câu đã chấm mang trạng thái `GRADED` và có `gradedAt`. Lượt có câu chờ chấm mang trạng thái `PENDING_MANUAL_REVIEW`, vẫn có biên nhận và chưa có điểm cuối cùng.

Migration `V202612130004` tạo bảng điểm, kết quả từng câu và biên nhận công bố bất biến. Bản chấm tự động ban đầu có `scoreVersion = 1` và `ruleset = AUTO_V1`. Khi thay đổi thang điểm, dùng ruleset mới và thêm phiên bản điểm mới. Bài nộp trước migration mà chưa có bản ghi chấm vẫn trả biên nhận. Hệ thống chưa công bố điểm cho các lượt đó và `scoringStatus` là `null`.

## API kết quả

`GET /attempts/{attemptId}/result` dành cho chủ lượt làm còn quyền và đủ điều kiện truy cập lần giao bài. Cổng chính sách lấy `finalSubmittedAt`, `gradedAt`, `releasedAt` từ server và so với thời điểm server. Mọi chế độ cần lượt làm đã nộp và chấm xong. `AFTER_WINDOW_CLOSE` còn cần đến giờ đóng. `MANUAL_RELEASE` cần cả giờ đóng và công bố của giáo viên. `AFTER_FINAL_SUBMISSION` cho phép xem ngay khi lượt đã nộp và chấm xong.

| Mức chi tiết | Dữ liệu API học sinh |
| --- | --- |
| Đang khóa | Biên nhận, trạng thái và lý do khóa |
| `SCORE_ONLY` | Thêm tổng điểm và điểm tối đa |
| `SCORE_AND_CORRECTNESS` | Thêm nội dung, phương án, câu trả lời của học sinh, kết quả và điểm từng câu |
| `FULL_EXPLANATION` | Thêm đáp án đúng cho câu khách quan, dưới dạng `choiceKey`, `statements` hoặc `text` |

FULL_EXPLANATION hiện gồm điểm + đúng/sai + đáp án đúng. Lời giải sẽ bổ sung ở story sau. Đáp án chuẩn hóa, ruleset và hướng dẫn chấm chỉ dành cho API giáo viên.

- `GET /assessments/{assessmentId}/assignments/{assignmentId}/results` liệt kê lượt đã nộp và trạng thái công bố. `finalScore` bằng `null` khi đang chờ chấm.
- `GET /assessments/{assessmentId}/assignments/{assignmentId}/results/{attemptId}` trả bản chấm chi tiết, gồm bản gốc, dạng chuẩn hóa, đáp án và hướng dẫn chấm nếu có. Hai API đọc yêu cầu `ASSESSMENT_MANAGE` hoặc `ASSESSMENT_REVIEW`, cùng `CLASSROOM_READ` và quyền đọc lớp trong workspace.
- `POST /assessments/{assessmentId}/assignments/{assignmentId}/feedback-release` yêu cầu `ASSESSMENT_MANAGE` và quyền đọc lớp. Chỉ dùng với `MANUAL_RELEASE`. Lần đầu trả 201 và ghi audit `ATTEMPT_FEEDBACK_RELEASED` cùng `releasedAt` và người công bố. Lần gọi lại trả 200 với biên nhận gốc. Cổng học sinh tiếp tục áp dụng điều kiện thời điểm và trạng thái chấm.

## Trên portal

Học sinh mở **Xem kết quả** từ biên nhận nộp bài. Giáo viên mở **Kết quả bài làm** trong từng lần giao để xem các lượt đã nộp hoặc mở chi tiết. Khi lần giao dùng chế độ thủ công và người xem có quyền công bố, nút **Công bố kết quả** yêu cầu xác nhận trước khi gửi yêu cầu. Màn hình hiển thị giờ Việt Nam và phân biệt điểm tạm tính với điểm cuối cùng.

## Lịch sử câu hỏi

Backend ghi exposure theo workspace của đề tại thời điểm nộp đã được server ghi nhận. Chỉ câu có kết quả `CORRECT` được ghi outcome đúng. Các kết quả `PARTIALLY_CORRECT`, `INCORRECT` và `UNANSWERED` được ghi outcome sai. Câu đang chờ chấm chỉ có exposure. Adapter chỉ thay outcome khi timestamp server mới hơn timestamp đã lưu. Event `attempt.scored` đưa điểm và kết quả từng câu vào outbox, cùng phiên bản điểm và trạng thái để nhận biết điểm tạm tính.

## Nguồn dữ liệu phân tích câu hỏi (TM-207)

Cổng đọc `FinalizedItemResults` của module `attempt` truy vấn theo `workspaceId`, `assessmentId` và `publicationId`. Module gọi cổng phải kiểm tra tư cách thành viên đang hoạt động và quyền xem kết quả của bản phát hành. Truy vấn lấy các dòng thuộc `scoreVersion` lớn nhất của từng lượt đã nộp và dùng `scoredAt` làm thời điểm chốt. Lượt chưa nộp và bài nộp lịch sử chưa có bản ghi điểm được bỏ qua.

Cổng trả phiên bản câu hỏi đã ghim, lựa chọn trắc nghiệm hoặc các mệnh đề đã chọn, kết quả đúng/sai và điểm. Dữ liệu trả về loại trừ nội dung trả lời tự do, câu trả lời chuẩn hóa, khóa đáp án, hướng dẫn chấm, ruleset và mã học sinh. Mục có `outcome = PENDING_MANUAL_REVIEW` hoặc `score = null` vẫn được trả về với `eligible = false`. Các mục `CORRECT`, `PARTIALLY_CORRECT`, `INCORRECT` và `UNANSWERED` có điểm được đưa vào mẫu nếu đủ điều kiện consent.

Phân tích câu hỏi thuộc mục đích `LEARNING_ANALYTICS`. Khi cơ chế bắt buộc consent bật, các dòng của học sinh thiếu consent hợp lệ do chưa có, hết hạn, bị thu hồi hoặc đang tranh chấp có `eligible = false` và được ẩn lựa chọn. Các dòng đó bị loại khỏi mẫu thống kê. Điểm và kết quả chấm chính thức giữ nguyên. D21 vẫn ở trạng thái **Đề xuất**.

Hiện chưa có dấu vô hiệu hóa bản điểm. Vô hiệu do gian lận (D17) hoặc do chấm lại hay hủy bản điểm (D16) thuộc story sau. Mọi cơ chế loại bài sau này phải đi qua `FinalizedItemResults` và mở rộng cả truy vấn SQL lẫn ánh xạ kết quả của cổng.

## Kiểm thử

- `AutoGraderTests` và `ShortAnswerNormalizerTests` kiểm tra thang điểm, làm tròn, câu bỏ trống, chuẩn hóa và trạng thái chờ chấm.
- `AttemptResultServiceTests` kiểm tra thời điểm công bố, mức chi tiết và biên nhận lịch sử. `AttemptScoringApiTests` kiểm tra ghi điểm, replay, lịch sử, dữ liệu được phép ở từng mức công bố, quyền xem, công bố thủ công và audit.
- `FinalizedItemResultServiceTests` kiểm tra điều kiện lấy mẫu, consent và ẩn lựa chọn. `AttemptFinalizedItemResultsApiTests` kiểm tra cổng đọc theo phạm vi, phiên bản điểm mới nhất, dữ liệu được phép trả về và bài nộp lịch sử.
- `AttemptMigrationTests` kiểm tra Flyway và tính bất biến của ba bảng mới. `AttemptConsentApiTests` kiểm tra việc chặn nộp và chấm khi consent bị rút. `AttemptSubmitApiTests`, các bộ test policy và lặp câu hỏi tiếp tục kiểm tra hành vi nền.
- OpenAPI và event contract cases kiểm tra các response mẫu và payload outbox.

## Chấm lại (TM-143)

Xem [phản hồi câu hỏi và chấm lại](attempt-regrade.md) để biết cách sửa đáp án, ghi phiên bản điểm và thông báo kết quả.
