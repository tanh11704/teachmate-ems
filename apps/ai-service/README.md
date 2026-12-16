# TeachMate AI

CLI nghiên cứu chạy trên CPU để huấn luyện BKT, DKT và SAKT. Xem
[giao thức thực nghiệm](../../docs/research/kt-baselines.md) để chuẩn bị snapshot, tạo split và đọc registry.

CLI `irt-calibrate` hiệu chỉnh câu hỏi theo bậc trên CPU và lưu kết quả vào MLflow.
Xem [giao thức hiệu chỉnh IRT](../../docs/research/irt-calibration.md) để chạy smoke test và đọc chẩn đoán.

## Cài đặt

Cài [uv](https://docs.astral.sh/uv/getting-started/installation/) trên Windows hoặc macOS, rồi chạy từ
thư mục gốc của repo. uv có thể cài Python 3.12 nếu máy chưa có phiên bản này. Lần cài đầu tải các gói
đã pin trong `uv.lock`, gồm wheel PyTorch cho CPU.

```sh
cd apps/ai-service
uv python install 3.12
uv sync --frozen
```

## Chạy smoke test

Các đường dẫn trong config được tính từ thư mục làm việc `apps/ai-service`.

```sh
uv run --frozen kt-baselines synthetic --out .research/synthetic --students 60 --seed 7
uv run --frozen kt-baselines split --config configs/baselines/synthetic-smoke.yaml
uv run --frozen kt-baselines train --config configs/baselines/synthetic-smoke.yaml --model all
```

CLI mặc định yêu cầu Git sạch. Khi đang phát triển, thêm `--allow-dirty` vào lệnh `train` để chạy smoke
test với nhãn `reproducible=false`. Lệnh in AUC, NLL, Brier, số target, version và ID run.

Từ thư mục gốc, chạy `make check-ai` để đồng bộ môi trường, lint, kiểm tra định dạng và chạy pytest.
Việc tiếp theo cho CI là job tùy chọn `AI research quality` dùng `setup-uv`, chạy `make check-ai` với
timeout 15 phút.

Dữ liệu synthetic chỉ kiểm chứng pipeline và không phải bằng chứng nghiên cứu. Config EdNet KT1 là
mẫu cho snapshot cục bộ do story dataset chuẩn bị. Registry SQLite và artifact nằm trong
`.research/` trên máy chạy.

## Feature hành vi BAKT v1

`teachmate_ai.kt.behavioral_features` cung cấp `build_training_features` cho batch replay và
`build_prediction_features` cho một câu hỏi trong một lượt làm bài. Hai đường gọi nhận cùng schema
đầu vào và cùng tham số `feature_version`. Lưu phiên bản này trong metadata model và truyền lại khi
dự đoán. Phiên bản chưa hỗ trợ trả lỗi `BEHAVIORAL_FEATURE_SCHEMA_INVALID`. Mọi thay đổi thứ tự,
đơn vị hoặc ngữ nghĩa của vector cần phiên bản feature mới.

Mỗi đầu vào gồm `schema_version: 1`, `attempt_started_at` và danh sách `observations` của **cùng
một câu hỏi trong một lượt làm bài**. Mỗi quan sát có `id` ổn định, `kind`, `occurred_at`,
`available_at` (lần đầu pipeline được phép đọc bản ghi) và `value` khi áp dụng. Đây là schema
Python nội bộ. Nơi chuẩn bị dữ liệu chịu trách nhiệm gom đúng workspace, học sinh, lượt làm bài
và item, đồng thời kiểm tra điều kiện sử dụng dữ liệu theo D21 trước khi cung cấp đầu vào.

| Cột theo thứ tự v1 | Giá trị                                                                                                                                                                                                                           |
| ------------------ | --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `correct`          | Giá trị `0/1` của quan sát `item.correctness` mới nhất, từ kết quả hợp lệ đã sẵn sàng sử dụng.                                                                                                                                    |
| `difficulty_index` | Chỉ số độ khó hữu hạn trong `[0, 1]` từ quan sát `item.difficulty` mới nhất. Chỉ số cao hơn nghĩa là khó hơn.                                                                                                                     |
| `elapsed_seconds`  | Tổng số giây của các lượt xem đã kết thúc. Mỗi `visit.ended` chứa thời điểm bắt đầu trong `value` và thời điểm kết thúc trong `occurred_at`. Các lượt xem phải nằm sau mốc bắt đầu bài, có thể tiếp giáp và không được chồng lấn. |
| `answer_changes`   | Số quan sát `answer.changed` kể từ lần mở câu hỏi.                                                                                                                                                                                |
| `skipped`          | `1` nếu ghi nhận ít nhất một quan sát `question.skipped`, ngược lại là `0`.                                                                                                                                                       |
| `revisits`         | Số quan sát `question.revisited` kể từ lần mở câu hỏi.                                                                                                                                                                            |

Ba cột hành vi cuối cần `question.opened` để xác nhận nguồn đã bắt đầu theo dõi đủ ba loại hành vi.
Mỗi lần đổi, bỏ qua hoặc quay lại dùng một ID cho một lần phát sinh. Gửi lại cùng ID chỉ tính một
lần. Giá trị `0` có mask bật biểu thị số sự kiện đã ghi nhận tại thời điểm đó. Cột thiếu bằng chứng
nhận giá trị `0.0` và mask tắt. Thời gian thiếu mốc bắt đầu bài, thiếu lượt xem đã kết thúc hoặc có
khoảng thời gian đảo ngược/chồng lấn thì được mask. Baseline BKT, DKT và SAKT tiếp tục dùng snapshot
riêng. Nguồn cũ thiếu các quan sát này để trống trường tương ứng khi chuẩn bị đầu vào BAKT.

Chọn `as_of` theo thời điểm thực sự cần tạo dự đoán. Mốc thời gian dùng ISO 8601 có offset, tối đa
sáu chữ số phần giây. Phép biến đổi chỉ dùng bản ghi có `occurred_at <= available_at < as_of`.
Bản ghi thiếu timestamp hoặc có timestamp bất thường bị bỏ qua. Khi huấn luyện, lưu label của câu cần
dự đoán riêng, replay lịch sử với `as_of` trước khi câu đó được trả lời và giữ lịch sử phiên bản của
độ khó cùng mốc availability gốc. Tính lại độ khó từ toàn bộ snapshot hoặc lấy mốc xảy ra thay cho
mốc availability sẽ khiến replay sai.

```python
from teachmate_ai.kt.behavioral_features import (
    FEATURE_VERSION,
    build_prediction_features,
    build_training_features,
)

item = {"schema_version": 1, "observations": []}
cutoff = "2026-01-01T08:00:00Z"
training = build_training_features([(item, cutoff)], feature_version=FEATURE_VERSION)
prediction = build_prediction_features(item, as_of=cutoff, feature_version=FEATURE_VERSION)
assert training[0] == prediction
```

## Pipeline BAKT trên telemetry giả (kiểm tra pipeline)

Dữ liệu giả có đúng định dạng quan sát của `behavioral_features` v1 (TM-84). Vì vậy, khi có telemetry
pilot thật, chỉ cần thay bước 1 bằng bước xuất dữ liệu thật; các bước còn lại giữ nguyên. Kết quả trên
dữ liệu giả **chỉ chứng minh pipeline chạy đúng**, không phải kết quả khoa học. Công thức sinh dữ liệu nằm
trong docstring của `teachmate_ai/kt/synthetic_bakt.py` (kế hoạch BAKT-CAT §4.2).

```powershell
# 1. Telemetry giả: có tín hiệu hành vi, và bộ null (behavior_signal = 0) để kiểm tra chống vòng lặp
uv run --frozen kt-baselines synthetic-bakt --out .research/synthetic/bakt-v1/raw --students 3000 --seed 42 --behavior-signal 1.0 --attempts 6 12
uv run --frozen kt-baselines synthetic-bakt --out .research/synthetic/bakt-v1-null/raw --students 3000 --seed 42 --behavior-signal 0.0 --attempts 6 12

# 2. Quan sát -> snapshot BAKT qua behavioral_features v1 (mỗi câu tính tại lúc câu kế tiếp được mở)
uv run --frozen kt-baselines bakt-prepare --events .research/synthetic/bakt-v1/raw/events.parquet --items .research/synthetic/bakt-v1/raw/items.parquet --out .research/synthetic/bakt-v1/interactions.parquet --source synthetic --license CC0-1.0

# 3. Split cố định theo học sinh, rồi train BKT, DKT, SAKT, BAKT và bakt-nobeh trên cùng target
uv run --frozen kt-baselines split --config configs/bakt/synthetic.yaml
uv run --frozen kt-baselines train --config configs/bakt/synthetic.yaml --model all

# 4. So sánh với khoảng tin cậy bootstrap theo học sinh
uv run --frozen kt-baselines compare --config configs/bakt/synthetic.yaml --models bkt dkt sakt bakt --reference bakt-nobeh --out .research/bakt-compare/synthetic
```

Lặp lại bước 2–4 với `configs/bakt/synthetic-null.yaml`. Trên bộ null, khoảng tin cậy của ΔAUC giữa
`bakt` và `bakt-nobeh` phải chứa 0. Nếu BAKT vẫn hơn rõ rệt thì pipeline có rò rỉ thông tin.

Snapshot BAKT là snapshot KT thường (5 cột) cộng thêm 10 cột: `difficulty_index`, `elapsed_seconds`,
`answer_changes`, `skipped`, `revisits` và mask của từng cột. BKT, DKT và SAKT bỏ qua các cột này.
Mỗi run lưu thêm `test_predictions.npz` để so sánh có ghép cặp giữa các model.
