# Hiệu chỉnh IRT theo bậc

Nhóm nghiên cứu chạy `irt-calibrate` ngoại tuyến trên snapshot tương tác có manifest. Mỗi cặp
`(item_id, question_version)` nhận bậc cao nhất đạt đủ điều kiện theo policy của lần chạy.

| Bậc | Trạng thái | Điều kiện và đầu ra |
| --- | --- | --- |
| `PRIOR` | `PRIOR_ONLY` | Mẫu dưới ngưỡng thống kê đơn giản. Dùng độ khó prior, không ước lượng độ bất định. |
| `SIMPLE_STATS` | `PROVISIONAL` | Đủ lượt trả lời. Độ khó là âm logit của tỷ lệ đúng đã làm trơn bằng pseudo-count. Khoảng Wilson 95% áp dụng cho tỷ lệ đúng quan sát. |
| `ONE_PL` | `CALIBRATED` | Đủ mẫu, đủ số đúng/sai, thuộc thành phần liên thông học sinh–câu hỏi lớn nhất và đạt kiểm tra hội tụ, độ khớp và ổn định. Mọi câu trong mô hình 1PL dùng chung một hệ số phân biệt dương. |
| `TWO_PL` | `CALIBRATED` | Câu đã đạt 1PL và đủ mẫu, đủ số đúng/sai theo ngưỡng 2PL. Mô hình đạt mức cải thiện BIC và câu đạt kiểm tra tham số, độ khớp và ổn định. Nếu bị từ chối, giữ đúng kết quả 1PL đã chọn. |

## Dữ liệu đầu vào

Snapshot là CSV hoặc Parquet với các cột KT v1 `user_id`, `item_id`, `skill_id`, `timestamp` (mili giây UTC)
và `correct` (0 hoặc 1), cộng cột số nguyên dương `question_version`. Loader kiểm tra SHA-256 theo
manifest và từ chối cột phiên bản bị thiếu, ô trống, kiểu boolean hoặc giá trị sai bằng
`DATASET_SCHEMA_INVALID`. Nguồn `pilot` bị chặn bằng `PILOT_CONSENT_REQUIRED`.

Khi chuẩn bị nguồn công khai thiếu phiên bản câu hỏi như EdNet hoặc Eedi, ghi tường minh
`question_version = 1` cho mọi dòng vào snapshot mới và tạo manifest mới theo SHA-256 mới. Giữ nguyên
snapshot và manifest cũ. Phiên bản 1 trong trường hợp này là nhãn quy ước, không chứng minh nội dung
câu hỏi từng giữ nguyên. Nếu nguồn có thông tin phiên bản, dùng phiên bản của nguồn. Dữ liệu TeachMate
và pilot luôn cần phiên bản thật. Loader không tự điền phiên bản.

Với từng học sinh và từng phiên bản câu hỏi, chỉ giữ câu trả lời có `timestamp` nhỏ nhất. Nếu trùng
thời điểm, giữ dòng xuất hiện trước trong snapshot. Lần đầu trong snapshot có thể khác lần đầu ngoài
thực tế. Áp dụng quy tắc trước khi đếm mẫu, tính số đúng/sai, kiểm tra ngưỡng, fit và bootstrap.
`sampleSize` là số học sinh khác nhau của phiên bản đó. `droppedRepeats` là tổng số lượt bị bỏ,
kể cả khi bằng 0. Artifact không chứa ID học sinh. Câu hỏi chưa có lượt trả lời không xuất hiện trong báo cáo.

## Phương pháp và cách đọc chẩn đoán

Cả hai mô hình dùng cùng hàm fit bằng cực đại hóa hợp lý biên với EM, thang năng lực chuẩn
`N(0,1)` và tích phân số trên lưới cố định từ -6 đến 6. Mô hình dùng `logit(P) = a*theta + d`,
báo cáo độ khó `b = -d/a` và độ phân biệt `a`. Fit 2PL chỉ giải phóng hệ số phân biệt cho ứng viên đủ
điều kiện, giữ một hệ số chung cho các câu còn lại và dùng cùng ma trận tương tác thưa của 1PL.
BIC là `k*log(n) - 2*logLikelihood`, với `k` là số tham số tự do và `n` là số học sinh trong tập fit.
Cổng so sánh mô hình dùng `BIC_1PL - BIC_2PL`.
Nếu mỗi học sinh chỉ có một lượt trả lời trong tập fit, dữ liệu thiếu thông tin để nhận dạng độ phân
biệt chung. Lần fit đó không đủ điều kiện nâng bậc.

Bootstrap lấy mẫu lại theo học sinh với seed con riêng cho mỗi bậc. `standardErrors` dùng độ lệch
chuẩn thực nghiệm và `interval95` dùng phân vị 2,5% và 97,5% cho `a` và `b` từ các lần fit hợp lệ.
Một lần fit thiếu lượt trả lời có trọng số cho câu hỏi được tính là thất bại cho câu đó trong
`bootstrapConvergedFraction`. RMSD là sai lệch có trọng số giữa tỷ lệ đúng theo hậu nghiệm và xác
suất mô hình tại các nút lưới. RMSD phụ thuộc mô hình và không đo khả năng khái quát trên tập độc lập.
Các tham số 1PL được giữ lại và tham số 2PL được nâng bậc chỉ cùng quy chiếu theo thang `N(0,1)`.

`reasons` ghi lý do từ chối bậc kế tiếp. Chẩn đoán số trên câu hỏi đi cùng bậc đã chọn.

| Mã | Ý nghĩa |
| --- | --- |
| `LOW_SAMPLE` | Thiếu số học sinh. |
| `NO_RESPONSE_VARIANCE` | Thiếu lượt đúng hoặc sai theo ngưỡng. |
| `DISCONNECTED` | Nằm ngoài thành phần liên thông được dùng để fit. |
| `NOT_CONVERGED` | Fit không hội tụ hoặc tỷ lệ bootstrap hội tụ dưới ngưỡng. |
| `UNSTABLE_DIFFICULTY` / `UNSTABLE_DISCRIMINATION` | Độ bất định không ước lượng được hoặc vượt ngưỡng áp dụng. |
| `PARAMETER_OUT_OF_RANGE` | Tham số nằm ngoài miền cho phép. |
| `POOR_FIT` | RMSD vượt ngưỡng hoặc không tính được. |
| `NO_BIC_IMPROVEMENT` | Mức cải thiện BIC chưa đủ để nâng lên 2PL. |

## Chạy smoke test và tái lập

Chạy từ `apps/ai-service` với một thư mục đầu ra mới.

```sh
uv sync --frozen
uv run --frozen irt-calibrate synthetic --out .research/irt-synthetic --students 400 --seed 7
uv run --frozen irt-calibrate run --config configs/irt/synthetic-smoke.yaml --allow-dirty
```

Nếu chỉ muốn chạy lại calibration, dùng lại snapshot đã tạo và chạy lệnh cuối. Chạy chính thức
yêu cầu Git sạch. `--allow-dirty` đánh dấu run và model version với `reproducible=false`.

MLflow đăng ký `<prefix>-staged` cho mọi kết quả hợp lệ, kể cả khi toàn bộ câu hỏi giữ bậc thấp.
Tag lưu phiên bản policy, nguồn và SHA-256 snapshot, ID snapshot, hash config, commit, seed, phiên bản
Python và NumPy cùng SHA-256 của `uv.lock`. Run lưu `dataset.manifest.json`, `config.yaml` và
`model/calibration.json`. Báo cáo calibration chứa số câu theo bậc, chẩn đoán hai mô hình nếu đã fit
và kết quả xếp theo ID câu hỏi và phiên bản. `calibrationId` là SHA-256 của commit, SHA-256 snapshot,
hash config và SHA-256 của lockfile ghép theo thứ tự đó. Báo cáo không ghi timestamp. Cùng đầu vào
trên môi trường CPU tương đương cho báo cáo giống nhau từng byte. Khác biệt nền tảng hoặc thư viện
số có thể ảnh hưởng các chữ số cuối. Registry SQLite và artifact smoke nằm trong `.research/`.

## Giới hạn sử dụng

[D14](../process/decision-register.md) vẫn ở trạng thái **Đề xuất**. Mọi trường trong `gates`, kể cả
`policy_version`, đều bắt buộc. CLI từ chối cấu hình thiếu hoặc sai với `CONFIG_INVALID`, mã thoát 2,
trước khi tạo run. Policy bắt đầu bằng `synthetic-` chỉ chạy với nguồn synthetic. Config duy nhất
được giao là `synthetic-smoke-v1`. Kết quả synthetic chỉ kiểm tra pipeline và không phải bằng chứng
nghiên cứu. Nhóm Research có thể tạo policy phiên bản riêng cho benchmark thực nghiệm. Chỉ đưa
tham số từ dữ liệu thật vào ngân hàng câu hỏi sau khi D14 được chấp nhận và các bước kiểm soát
chất lượng, tích hợp của TM-93 và TM-94 hoàn tất.

Worktree này không có dataset Eedi hay mã 1PL của TM-83. TM-91 triển khai và kiểm chứng 1PL trên
synthetic, chưa hiệu chỉnh trên Eedi hay bất kỳ dữ liệu thật nào. Người phụ trách cần đối chiếu
sản phẩm TM-83 trước khi merge. Nếu tìm được mã 1PL của TM-83, xử lý việc hợp nhất ở ticket riêng.
Chi phí bootstrap tăng theo số lượt trả lời và số lần fit. Đo hiệu năng trước khi chạy trên tập quy mô lớn.
