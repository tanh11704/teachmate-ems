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
