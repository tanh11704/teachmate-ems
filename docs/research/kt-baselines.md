# Baseline knowledge tracing (TM-85)

Nhóm nghiên cứu dùng BKT, DKT và SAKT để thiết lập phép so sánh với BAKT trên cùng dữ liệu, split và
target. DKT là baseline correctness-only dùng skill và đúng/sai. SAKT dự đoán theo item đích từ lịch
sử skill và đúng/sai. BKT ước lượng trạng thái thành thạo theo skill.

**Kết quả trên synthetic không phải bằng chứng nghiên cứu.** Lần chạy baseline trên EdNet là việc
tiếp theo, sau khi story dataset chuẩn bị snapshot. Kết quả so sánh BAKT được báo cáo theo dữ liệu
quan sát được, kể cả khi BAKT có kết quả thấp hơn baseline.

Ablation `correctness-only same-encoder` trong [kế hoạch nghiên cứu](ai-research-plan.md#baselines)
chuyển sang **TM-86** và phải dùng cùng split, quy tắc target và registry với TM-85.

## Snapshot v1

Chuẩn bị CSV hoặc Parquet với một dòng mỗi tương tác. Các cột ngoài schema v1 được bỏ qua.

| Cột         | Giá trị                                  |
| ----------- | ---------------------------------------- |
| `user_id`   | Chuỗi định danh học sinh đã ẩn danh      |
| `item_id`   | Chuỗi định danh câu hỏi                  |
| `skill_id`  | Chuỗi chứa đúng một skill                |
| `timestamp` | Số nguyên 64 bit, Unix epoch theo ms UTC |
| `correct`   | Số nguyên `0` hoặc `1`                   |

Cột bắt buộc có giá trị, và bộ `(user_id, timestamp, item_id)` phải duy nhất. Pipeline sắp xếp theo
học sinh và timestamp, giữ thứ tự nguồn nếu timestamp trùng nhau trong một học sinh.

Manifest JSON chứa `schemaVersion=1`, `snapshotId`, `source`, `license`, `createdAt` (ISO 8601
UTC), `sha256` của tệp và `rowCount`. `source` nhận `synthetic`, `ednet` hoặc `pilot`.
`skillMapping` mặc định là `first_tag`. Dùng `single` nếu dữ liệu nguồn chỉ có một skill mỗi item.

Với nhiều tag, bước chuẩn bị snapshot chọn tag đầu tiên theo đúng thứ tự trường tags của nguồn
(`questions.csv` cho EdNet). Nhân bản tương tác khiến một câu trả lời bị chấm nhiều lần, thổi phồng
số target và có thể thổi phồng AUC. Việc đó làm mất tính nhất quán của tập target khi so sánh các
model. CLI báo số dòng vi phạm nếu `skill_id` chứa dấu `;`.

`ednet.yaml` là mẫu cho **EdNet KT1**, yêu cầu tệp cục bộ dưới `data/ednet/` và manifest
`source=ednet`, license **CC BY-NC 4.0**. Số học sinh lấy mẫu cần Research xác nhận trong story
dataset. Khi thiếu snapshot, CLI trả `DATASET_NOT_FOUND`.

**Dữ liệu pilot Việt Nam cần consent riêng cho Research / Model Training được phê duyệt theo
[D21-TM-171](../process/decision-register.md#d21-tm-171)** trước khi đưa vào thực nghiệm. CLI nhận
`pilot` trong schema manifest và chặn tạo split hoặc huấn luyện trên nguồn này trong TM-85.

## Chia tập và đánh giá

- Hai YAML khai báo tỉ lệ train/valid/test **70/10/20** và tối thiểu **5 tương tác mỗi học sinh**. Đây
  là các giá trị tạm do PO chốt. Research có thể đổi bằng cách tạo split mới với `splitId` và đường
  dẫn mới. Split cũ được giữ nguyên.
- Lọc học sinh có ít tương tác hơn ngưỡng rồi xáo danh sách học sinh đã sắp xếp với `split.seed`.
  Train và valid lần lượt nhận `floor(0.7 × N)` và `floor(0.1 × N)` học sinh với cấu hình hiện tại,
  còn test nhận phần còn lại. Mỗi học sinh chỉ thuộc một tập. Manifest ghi số học sinh bị loại qua
  `droppedStudents`.
- Tạo split trước bằng lệnh `split`. Lệnh `train` kiểm tra SHA-256 của snapshot, `splitId`, tham số
  chia và tính rời nhau của các tập. Cùng dữ liệu, seed và cấu hình chia cho cùng file split từng byte.
- Từ điển item/skill lấy duy nhất từ train. Giá trị mới ở valid/test dùng index `UNK=0` và được ghi
  số lần xuất hiện. BKT dùng tham số trung bình qua các skill đã học khi gặp skill mới.
- Mỗi model chấm đúng một lần mọi tương tác ở vị trí từ 1 trở đi của mỗi học sinh, với vị trí đếm từ 0. Dự đoán dùng các câu trả lời trước target. Các cửa sổ của DKT và SAKT chồng một tương tác để
  bao phủ toàn bộ target, kể cả chuỗi dài. Runner kiểm tra khóa target của từng dự đoán.
- BKT fit tham số trên train. DKT và SAKT dừng sớm và khôi phục checkpoint tốt nhất dựa trên NLL của
  valid. Runner chỉ mở test một lần cho mỗi model sau khi chốt lựa chọn. Dùng valid để thử siêu tham
  số và test để đánh giá cuối.
- Báo cáo AUC, NLL, Brier, accuracy với ngưỡng 0.5 và số target. NLL dùng xác suất giới hạn trong
  `[1e-7, 1 - 1e-7]`. Tập đánh giá rỗng hoặc chỉ có một nhãn trả lỗi.

## Registry và tái lập

Hai config dùng SQLite `sqlite:///.research/mlflow.db` và artifact cục bộ ở
`.research/mlartifacts`. Mỗi run thành công thêm một version dưới tên `<prefix>-<model>`. Run và
version ghi commit Git, hash/ID snapshot và split, `config_hash`, `seed`, `skill_mapping`, phiên bản
Python/PyTorch và hash `uv.lock`. Artifact gồm config đã resolve, thông tin snapshot, manifest split,
metrics, trọng số hoặc tham số model và từ điển item/skill với khóa băm.

Registry cục bộ chỉ lưu ID học sinh ẩn danh trong bản sao manifest split ở thư mục gitignore. Run
không gửi dữ liệu thô hay ghi ID học sinh vào tag, tham số hoặc metric. Với tracking URI từ xa chỉ
đính kèm tóm tắt split dạng số lượng. Chuyển sang server hay kho artifact dùng chung là việc hạ tầng
tiếp theo.

Kết quả dùng để báo cáo chỉ lấy từ run có `reproducible=true`. Git sạch là mặc định. Lệnh
`--allow-dirty` cho phép chạy thử và gắn cả run lẫn version với `git_dirty=true` và
`reproducible=false`. Phép tái lập dùng cùng commit, snapshot khớp hash, split, config/seed, môi trường
pin trong `uv.lock` và nền tảng CPU tương đương. PyTorch chạy deterministic với một luồng.

Registry thuộc từng máy. Mất `.research/` sẽ mất lịch sử run. Có thể chạy lại từ commit, snapshot
khớp hash, file split và config. Giữ split và snapshot theo quy định lưu giữ dữ liệu.

## Lệnh chạy

Chạy từ `apps/ai-service` sau khi [cài môi trường](../../apps/ai-service/README.md).

```sh
uv run --frozen kt-baselines synthetic --out .research/synthetic --students 60 --seed 7
uv run --frozen kt-baselines split --config configs/baselines/synthetic-smoke.yaml
uv run --frozen kt-baselines train --config configs/baselines/synthetic-smoke.yaml --model all
```

Với tệp EdNet đã được chuẩn bị cục bộ, có thể tạo manifest rồi dùng config EdNet cho `split` và
`train`.

```sh
uv run --frozen kt-baselines snapshot --data data/ednet/kt1/interactions.parquet --source ednet --license "CC BY-NC 4.0"
```

| Mã lỗi                      | Điều kiện                                              |
| --------------------------- | ------------------------------------------------------ |
| `DATASET_NOT_FOUND`         | Thiếu snapshot, manifest hoặc tệp split                |
| `DATASET_SCHEMA_INVALID`    | Snapshot hoặc manifest sai schema                      |
| `DATASET_SNAPSHOT_MISMATCH` | Hash, số dòng hoặc nội dung split khác manifest        |
| `CONFIG_INVALID`            | YAML không hợp lệ, split khác cấu hình hoặc đã tồn tại |
| `INSUFFICIENT_DATA`         | Tập rỗng, chỉ có một nhãn hoặc xác suất không hợp lệ   |
| `SPLIT_LEAKAGE`             | Trùng học sinh hoặc danh sách target không nhất quán   |
| `TEST_SET_ACCESS_FORBIDDEN` | Mở test trước khi chốt hoặc mở test lần hai            |
| `GIT_TREE_DIRTY`            | Worktree bẩn hoặc không xác định được commit Git       |
| `PILOT_CONSENT_REQUIRED`    | Nguồn pilot cần consent cho nghiên cứu hoặc huấn luyện |

Lỗi thực nghiệm trả exit code 2. Lỗi ngoài dự kiến giữ traceback và trả exit code 1.
