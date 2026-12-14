# DevOps / MLOps / Operations

## Múi giờ hệ thống

Múi giờ mặc định là `Asia/Ho_Chi_Minh` (UTC+7), cấu hình qua `SYSTEM_TIME_ZONE`.

- JVM dùng timezone này làm mặc định và Jackson dùng cho các kiểu ngày giờ có múi giờ.
- Hibernate và mọi kết nối Hikari chạy `SET TIME ZONE` khi mở connection.
- PostgreSQL container nhận cả `TZ`, `PGTZ` và server option `timezone`.
- Các cột thời điểm vẫn dùng `TIMESTAMPTZ`/`Instant`: PostgreSQL lưu một thời điểm tuyệt đối, nhưng session database hiển thị và diễn giải theo UTC+7.

Kiểm tra sau khi khởi động:

```bash
docker compose -f infrastructure/compose.yaml exec postgres \
  psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "SHOW timezone; SELECT now();"
```

## Environments
local -> test -> staging -> production/demo.

## CI/CD
lint -> unit -> integration -> frontend -> AI tests -> build images -> deploy staging -> E2E/smoke -> manual gate.

## Observability
OpenTelemetry + Prometheus + Grafana + Loki. Track API latency/error, DB pool, Kafka lag, events/sec, AI inference latency and analytics latency.

## MLOps

### Tracking và registry cục bộ (TM-127)

Nhóm nghiên cứu dùng MLflow để lưu lần chạy, tải checkpoint và duyệt nội bộ BAKT/IRT.
Stack chỉ mở cổng loopback và dùng cho dữ liệu tổng hợp. Tracking, tài khoản, quyền
và artifact nằm trong volume `teachmate-mlflow-local_mlflow-data`. Máy chạy trainer
và kiểm thử cần Python 3.11 trở lên.

Trước lần khởi động đầu, cấp `MLFLOW_AUTH_ADMIN_PASSWORD` (ít nhất 12 ký tự) và
`MLFLOW_FLASK_SERVER_SECRET_KEY` qua môi trường. Khai báo username của các
System Admin được duyệt trong `TEACHMATE_MLFLOW_APPROVERS`, phân cách bằng dấu phẩy.
Dùng cùng danh sách khi cấu hình stack và khi chạy lệnh duyệt trên máy chủ cục bộ.
Danh sách rỗng sẽ chặn các thao tác duyệt. Cấu hình MLflow dùng basic-auth với quyền
mặc định READ và xác minh username với server trước khi script thao tác registry.

```bash
docker compose -f infrastructure/mlflow/compose.yaml up -d
python -m venv .mlflow-venv
. .mlflow-venv/bin/activate
python -m pip install -r scripts/mlops/requirements.txt
export MLFLOW_TRACKING_URI=http://127.0.0.1:5000
```

Trên PowerShell, dùng `.\.mlflow-venv\Scripts\python.exe` và đặt
`$env:MLFLOW_TRACKING_URI = "http://127.0.0.1:5000"`. Đặt `$env:PYTHONUTF8 = "1"`
trước khi chạy trainer để MLflow in được liên kết run. Nếu đổi `MLFLOW_PORT`, dùng
cùng cổng trong URI. Cấp `MLFLOW_TRACKING_USERNAME` và `MLFLOW_TRACKING_PASSWORD`
cho phiên làm việc qua môi trường. Xóa biến mật khẩu bootstrap sau khi tạo admin
và thay mật khẩu admin đã tồn tại qua quản trị MLflow. Khi volume chưa có tài khoản
admin, MLflow 3.18 dừng khởi động nếu thiếu mật khẩu, mật khẩu dưới 12 ký tự hoặc
dùng giá trị mặc định cũ. Có thể khởi động lại với biến mật khẩu để trống khi volume
đã có admin. Dùng lệnh Compose `down` để dừng stack và giữ volume.

System Admin tạo hai experiment và hai registered model cùng tên
`teachmate-bakt`, `teachmate-irt`. Cấp EDIT cho tài khoản nghiên cứu trên đúng
experiment và registered model của họ. Có thể dùng MLflow Admin UI hoặc
`get_app_client("basic-auth", tracking_uri=...)` với
`grant_user_permission(username, "experiment", experiment_id, "EDIT")` và
`grant_user_permission(username, "registered_model", model_name, "EDIT")`.
Chỉ System Admin tạo và quản lý quyền trên hai registered model này. Hook phía
server ghi username đã xác thực vào `user_id` và chặn xóa model, version, run hoặc
experiment thuộc hai họ mô hình, kể cả khi tài khoản có MANAGE. Quy trình gỡ duyệt
giữ lại lịch sử và chỉ bỏ alias. Stack tắt MLflow Assistant và job execution phía
server để tài khoản tracking luôn dùng basic-auth khi ghi registry.

#### Chạy các runner trong AI service

Cài môi trường theo [README của AI service](../../apps/ai-service/README.md) và chạy
các CLI ở thư mục `apps/ai-service`. Đặt `registry.tracking_uri` trong YAML về
địa chỉ loopback của MLflow. Cấp credential qua môi trường cho tài khoản nghiên cứu.

- **IRT:** Đặt `experiment_name: teachmate-irt` và `register_candidate: true` trong
  bản sao config hiệu chỉnh. Chạy `uv run --frozen irt-calibrate run --config <config.yaml>`.
  Run ghi hash snapshot, phiên bản dữ liệu/feature, Git SHA, tham số và metric TM-93.
  Phiên bản ứng viên tham chiếu bundle có checksum, chứa báo cáo hiệu chỉnh, manifest
  và config. Ứng viên trượt gate vẫn lưu được để xem lại. Dùng `--allow-dirty` cho
  smoke test trong worktree đang sửa. Run IRT với worktree đang sửa vẫn tải được
  theo số phiên bản. Để duyệt phải chạy lại từ worktree sạch và có tham số bất biến
  `git_dirty=false`. Các run IRT cũ thiếu tham số này cũng cần chạy lại để được duyệt.
- **KT baselines:** Chạy `uv run --frozen kt-baselines train --config <config.yaml> --model all`.
  Cấp EDIT trên experiment và từng registered model baseline đã tạo trước.
  BKT, DKT và SAKT ghi provenance cùng các tham số, metric và checkpoint hiện có.
  Version được đăng ký theo `registered_model_prefix` của từng baseline.
- **BAKT:** Chưa có trainer BAKT. Registry dành tên `teachmate-bakt` và có helper
  `scripts.mlops.tracking.track_training` cho điểm tích hợp sau này.

Giữ snapshot riêng theo phiên bản và kiểm tra SHA-256 trước khi chạy lại.
Artifact và metadata chỉ chứa đầu ra được phép chia sẻ. Nếu đăng ký bị gián đoạn
sau khi run đã `FINISHED`, tra version theo Run ID trước khi chạy lại. Để lấy
artifact cũ theo số phiên bản, dùng `scripts.mlops.tracking.download_candidate`
để kiểm tra run nguồn và checksum trước khi ghi ra đĩa.

#### Duyệt nội bộ

```bash
python -m scripts.mlops.promotion promote 1 --family irt
python -m scripts.mlops.promotion download-approved irt-bundle.zip --family irt
python -m scripts.mlops.promotion revoke --family irt --reason "Đã hết hiệu lực đánh giá"
```

Lệnh `promote` kiểm tra System Admin trong danh sách duyệt, người tạo run khác
người duyệt, nguồn gốc, checksum bundle và điều kiện metric. Với IRT, gate TM-93
phải đạt trên run và khớp với báo cáo trong bundle. Một ứng viên dùng dữ liệu tổng
hợp chỉ có thể được duyệt cho kiểm thử nội bộ khi đạt toàn bộ gate đã công bố. Kết
quả đó chỉ xác minh pipeline và trạng thái `publication` của báo cáo vẫn là `BLOCKED`.
Bundle ứng viên chứa `metrics.json` với các giá trị đã ghi vào run. Lệnh duyệt,
máy chủ và lệnh tải bản đã duyệt kiểm tra checksum và đối chiếu toàn bộ metric
trước khi sử dụng. Bundle cũ thiếu tệp này cần tạo lại từ lần chạy mới để duyệt.
Máy chủ khóa các API ghi metadata khi run kết thúc hoặc đã tham chiếu từ một
version thuộc hai họ mô hình. API artifact từ chối xóa các bundle được bảo vệ,
kể cả thao tác xóa cả thư mục chứa bundle.
Run còn `RUNNING` và chưa được một version bảo vệ tham chiếu có thể upload
artifact. Khi một trong hai điều kiện này thay đổi, API từ chối ghi vào thư mục
artifact của run. Compose dùng một worker Gunicorn để giữ chung khóa ghi trong
suốt lần upload, chuyển trạng thái run hoặc đăng ký version. Kho artifact lưu
cục bộ không dùng multipart upload.
Khi đạt, lệnh ghi bản
ghi `promotion.<UTC>` rồi gắn alias `approved-internal`. Alias chuyển sang phiên bản
mới khi duyệt lần tiếp theo. Người dùng vẫn tải được bản cũ theo số phiên bản.
Duyệt lại đúng phiên bản hợp lệ đang giữ alias không ghi thêm audit. Gỡ duyệt lưu
lý do và xóa alias, giữ lại run, version và artifact.

`download-approved` chỉ tải khi alias khớp với quyết định hợp lệ mới nhất của họ
mô hình. Nếu lần ghi alias gián đoạn sau khi ghi audit, chạy lại cùng lệnh và cùng
tài khoản để hoàn tất lần ghi. Các lệnh chạy trên máy chủ cục bộ dùng chung khóa để
tuần tự hóa thao tác. Dùng một worker như cấu hình Compose để bảo vệ thao tác ghi
tag audit nối tiếp. Luồng duyệt và các từ chối do quality gate lưu username,
thời điểm UTC, bản policy, SHA-256 policy, các metric đã so, kết quả và lý do.
Lỗi xác thực, phân quyền và yêu cầu thiếu version bị chặn trước khi ghi quyết định.

File `scripts/mlops/promotion-policy.json` ban đầu là `pending` cho cả hai họ,
vì vậy mọi lần chuyển ứng viên sang đã duyệt sẽ bị chặn. Khi nhận bản ghi duyệt,
server kiểm tra metric, hash policy và checksum của bundle trong kho artifact.
Với IRT, server đối chiếu thêm báo cáo gate TM-93 trong bundle. Research và PO đưa thay
đổi qua PR review, tăng `policy_version`, đặt `status` thành `approved`, điền
`approved_by` với các khóa `research` và `po`, `approved_at` dạng ISO 8601 UTC,
`decision_ref` và danh sách `conditions` gồm `metric`, `direction`, `threshold`.
`auc`, `accuracy`, `f1` dùng `>=`. `log_loss`, `brier`, `ece` dùng `<=`.
Với IRT, Research đặt thêm tên metric ổn định và khai báo chiều so sánh.
Gate dùng ngưỡng tuyệt đối. Khi tích hợp inference trong phạm vi khác, ghi model
version và feature version vào kết quả và audit theo FR-AI-06.

#### Kiểm thử cục bộ

```bash
python -m pip install -r scripts/mlops/requirements.txt ruff==0.17.6
make check-mlops
```

Kiểm thử mở server loopback tạm với tài khoản, SQLite, artifact và file policy
fixture riêng. Policy thật trong repository giữ nguyên. CI chạy cùng target trong
job `MLflow registry quality`. Có thể đặt `MLOPS_PYTHON` và `MLOPS_RUFF` khi dùng
các công cụ từ virtualenv riêng.

## Delivery
Docker Compose is mandatory reproducible environment. k3s/Kubernetes manifests are optional scale demonstration, not a requirement for every local run.
