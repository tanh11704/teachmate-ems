# Giám sát và xử lý cảnh báo

Dashboard **Vận hành TeachMate** dành cho người vận hành hạ tầng. Grafana đọc metric từ Prometheus và trace từ Jaeger. Prometheus đánh giá các rule và gửi kết quả sang Alertmanager.

Cấu hình khai báo trực tiếp target giám sát yêu cầu Docker Compose 2.23.1 trở lên.

## Chạy local

Chạy `make bootstrap`, sau đó cập nhật các cờ trong `.env` local trước khi chạy `make stack-observability` và `make backend`:

```dotenv
OTLP_METRICS_ENABLED=true
OTLP_METRICS_URL=http://localhost:9090/api/v1/otlp/v1/metrics
OTLP_TRACING_ENABLED=true
OTLP_TRACING_URL=http://localhost:4318/v1/traces
KAFKA_PUBLISHER_ENABLED=true
OBSERVABILITY_KAFKA_EXPORTER_EXPECTED=true
```

Mặc định Grafana ở <http://localhost:3000/d/teachmate-operations>, Prometheus ở <http://localhost:9090> và Alertmanager ở <http://localhost:9093>. Dùng tài khoản Grafana local đã bootstrap. Nếu đổi cổng ở `.env`, cập nhật cả `OTLP_METRICS_URL` và `OTLP_TRACING_URL` tương ứng. Khi thử bằng dữ liệu giả lập, có thể đặt `TRACING_SAMPLE_PROBABILITY=1.0` để dễ tìm trace. Gửi vài request vào API, chờ ít nhất hai chu kỳ xuất metric, rồi kiểm tra các biểu đồ HTTP. Probe Actuator được loại khỏi hai biểu đồ HTTP.

## VPS demo

Trong lần triển khai được duyệt, cấu hình `COMPOSE_PROFILES=events,observability,observability-kafka` và bật `OTLP_METRICS_ENABLED`, `OTLP_TRACING_ENABLED`, `KAFKA_PUBLISHER_ENABLED` cùng `OBSERVABILITY_KAFKA_EXPORTER_EXPECTED` trong `.env` của VPS. Bộ file cấu hình được lấy từ `infrastructure/deploy/`. Dùng SSH tunnel đến cổng loopback:

```bash
ssh -N -L 3000:127.0.0.1:3000 -L 9090:127.0.0.1:9090 -L 9093:127.0.0.1:9093 -L 16686:127.0.0.1:16686 teachmate@<host>
```

Mở dashboard **Vận hành TeachMate**. Chọn **Tra cứu trace** để mở Jaeger trong Grafana Explore với khoảng thời gian đang xem. Có thể tìm theo trace ID lấy từ log nội bộ. Jaeger lưu trace trong bộ nhớ, giới hạn 20.000 trace và mất dữ liệu trace khi restart. Prometheus giữ lịch sử theo giới hạn 15 ngày hoặc 2 GB, tùy giới hạn nào tới trước.

CD tính lại hash của cấu hình khi triển khai, gồm file rule, cấu hình Grafana và file Alertmanager đang được chọn. Khi hash đổi, CD tạo lại các container đang bật để gắn file mới. Nếu sửa trực tiếp trên VPS giữa hai lần triển khai, chạy `docker compose up -d --no-deps --force-recreate --wait prometheus grafana alertmanager` để gắn lại file.

Nếu tắt Kafka, dừng `kafka-exporter` và `kafka` trước khi bỏ `observability-kafka` và `events` khỏi danh sách profile, rồi đặt `KAFKA_PUBLISHER_ENABLED=false` và `OBSERVABILITY_KAFKA_EXPORTER_EXPECTED=false`. Nếu chỉ tắt bộ giám sát, dừng `kafka-exporter`, `alertmanager`, `grafana`, `prometheus`, `jaeger`, bỏ hai profile observability và đặt hai cờ OTLP cùng `OBSERVABILITY_KAFKA_EXPORTER_EXPECTED` về `false`. Chạy lại Compose để áp dụng cấu hình.

## Cảnh báo và quyền truy cập

- Các rule có thời gian chờ 5 phút. Lỗi HTTP gom theo dịch vụ, Kafka gom theo consumer group cố định và alert DB gom theo dịch vụ. Alertmanager gộp theo dịch vụ và tên cảnh báo, chờ nhóm 30 giây, cách các cập nhật nhóm ít nhất 5 phút và lặp lại cảnh báo đang mở sau 4 giờ. Khi bảo trì có kế hoạch, dùng silence có thời hạn ở Alertmanager.
- Người vận hành theo dõi alert trong Alertmanager qua SSH tunnel. Để gửi ra kênh trực, dùng bản sao cấu hình Alertmanager trên VPS với receiver đã được duyệt. Giữ thiết lập gom nhóm, cấu hình đích trong file riêng có quyền đọc giới hạn, kiểm tra bằng `amtool check-config`, rồi đặt `OBSERVABILITY_ALERTMANAGER_CONFIG` trỏ tới file đó. Dùng receiver thử nghiệm để xác nhận đã nhận cả cảnh báo và thông báo phục hồi trước khi nối kênh trực.
- Cấp Grafana Viewer cho người chỉ xem. Grafana yêu cầu đăng nhập, đồng thời tắt đăng ký, chia sẻ công khai và snapshot. Prometheus, Alertmanager và Jaeger được truy cập qua SSH tunnel. Chỉ mở các cổng vận hành trên loopback.
- Metric dùng nhãn HTTP theo mẫu route do framework xác định và trạng thái HTTP, tên pool kỹ thuật do ứng dụng đặt, cùng topic và consumer group đã cho phép. Giữ các tên cấu hình ở dạng kỹ thuật và loại dữ liệu nhận diện hoặc bí mật khỏi nhãn, tài nguyên OTLP, chú thích cảnh báo và ảnh chụp. Chỉ dùng trace trong phiên xử lý sự cố được cấp quyền.

## Playbook

### HTTP 5xx

1. Xác nhận cửa sổ xảy ra lỗi và tỷ lệ 5xx trên Grafana. Xem thời điểm release bằng `cat .release/current .release/history`.
2. Đối chiếu log core-service theo thời gian, correlation ID và trace ID. Mở Jaeger để xem span lỗi và kiểm tra readiness, DB pool hoặc dependency liên quan.
3. Giao sự cố cho người trực phụ trách dependency. Nếu lỗi bắt đầu cùng bản phát hành, áp dụng [quy trình rollback](deployment.md#rollback) tương ứng với tình trạng migration.
4. Xác nhận lỗi và alert đã hết. Lưu mốc thời gian và nguyên nhân đã loại dữ liệu nhạy cảm.

### Lag Kafka

1. Xác định consumer group trong alert hoặc panel **Lag hàng đợi Kafka**. Lag là số event sau offset đã commit. Nếu chưa có offset, Prometheus loại ước lượng âm và panel có thể chưa có dữ liệu.
2. Kiểm tra target `kafka-exporter` ở Prometheus, trạng thái Kafka và log consumer. Exporter chỉ thu topic domain mặc định `teachmate.domain-events.v1` và các group của notification, question import, question statistics và Student Twin. Khi đổi `NOTIFICATION_CONSUMER_GROUP`, `QUESTION_STATISTICS_CONSUMER_GROUP` hoặc `STUDENT_TWIN_CONSUMER_GROUP`, cập nhật `KAFKA_EXPORTER_GROUP_FILTER` trong cùng `.env` bằng regex neo đầu và cuối chỉ khớp các group kỹ thuật đã duyệt. Cập nhật bộ lọc topic nếu đổi topic domain.
3. Khôi phục consumer hoặc broker. Nếu backlog vẫn tăng, kiểm tra lỗi xử lý, retry hoặc dead-letter theo [quy trình event](../architecture/data-event-api.md). Giữ offset đã commit khi khôi phục.
4. Xác nhận consumer group có thành viên và lag giảm. Backlog của group còn hoạt động được theo dõi trên dashboard.

### DB pool

1. So sánh số connection đang dùng, tối đa và đang chờ trên panel **Kết nối PostgreSQL**.
2. Kiểm tra readiness PostgreSQL, transaction giữ connection lâu, lock và truy vấn chậm bằng tài khoản vận hành. Dùng metadata tổng hợp khi chia sẻ kết quả điều tra.
3. Xử lý transaction hoặc dependency gây nghẽn và đối chiếu giới hạn connection của PostgreSQL trước khi thay đổi cỡ pool. Xác nhận số chờ về 0 và alert đã hết.

### Outbox suy giảm

Khi Kafka, ClickHouse hoặc `ai-service` gián đoạn, học sinh vẫn làm và nộp bài
bình thường. Khi cảnh báo bật, chỉ các tính năng phân tích và AI bị chậm cập nhật.
Nếu Kafka không nhận được event, event thi đã lưu vẫn ở trạng thái `PENDING`
trong `platform.domain_event_outbox`.

1. Xem `teachmate_events_publisher_degraded` theo từng replica và đối chiếu log
   chuyển trạng thái của core-service. Xem `teachmate_events_outbox_pending` trên
   panel **Event đang chờ trong outbox** và `teachmate_events_outbox_oldest_pending_age_seconds`
   trong Prometheus. Số event chờ gồm cả `PENDING` và `FAILED` đang chờ gửi tới
   topic dead-letter. Backlog được lấy mẫu mỗi 30 giây theo mặc định, có thể chỉnh
   bằng `KAFKA_OUTBOX_METRICS_DELAY`. `CoreEventOutboxDegraded` bật sau 5 phút nếu
   publisher suy giảm hoặc event chờ lâu nhất đã vượt 300 giây.
2. Kiểm tra trạng thái broker Kafka, đường truyền từ core-service và quyền ghi
   topic. Khôi phục broker hoặc kết nối đến broker và giữ nguyên các hàng outbox.
   Relay tự gửi lại các event đến hạn theo `created_at` với cùng `eventId`.
   Nếu broker đã nhận event nhưng producer hết thời gian chờ xác nhận, cùng
   `eventId` có thể xuất hiện lại. Consumer phải khử trùng lặp theo `eventId`.
3. Xác nhận publisher về `0`, số event chờ giảm về `0` khi hàng đợi đã được xử lý
   và cảnh báo đã tắt trong Prometheus và Alertmanager. Nếu hàng đợi chưa giảm,
   kiểm tra lỗi gửi và topic dead-letter theo [quy trình event](../architecture/data-event-api.md).

### OTLP

1. Khi `OTLP_METRICS_ENABLED=true`, kiểm tra readiness của core-service, log xuất OTLP và endpoint `/api/v1/otlp/v1/metrics` của Prometheus. Metric JVM vẫn phải xuất khi API không có traffic.
2. Khôi phục đường truyền hoặc dịch vụ. Trong Prometheus, xác nhận `jvm_memory_used_bytes{job="TeachMate"}` có mẫu mới và cảnh báo đã hết.

### Đồng hồ nộp bài

1. Bật đồng bộ NTP trên host của từng replica core-service và PostgreSQL. Dùng
   công cụ quản lý thời gian của host (ví dụ `chronyc tracking` và
   `chronyc sources` nếu dùng chrony) để xác nhận host đã đồng bộ với nguồn được
   vận hành phê duyệt. Giám sát trạng thái đồng bộ và độ lệch tới nguồn NTP trên
   mỗi host để phát hiện cả trường hợp các host lệch cùng chiều.
2. Khi bật OTLP, core-service lấy mẫu `teachmate.clock.database.offset` mỗi phút.
   Trong Prometheus, tìm `teachmate_clock_database_offset_seconds` và kiểm tra theo
   từng instance. Giá trị là giờ PostgreSQL trừ giờ replica, ước lượng ở giữa hai
   thời điểm đọc quanh truy vấn. Nếu mất mẫu hoặc thấy độ lệch tăng, kiểm tra DB,
   độ trễ mạng rồi đối chiếu với trạng thái NTP trên hai host.
3. Trước khi nghiệm thu AC9, xác nhận NTP và giám sát trên toàn bộ replica phục vụ
   nộp bài. Luồng nộp dùng đồng hồ của replica tại ranh giới HTTP. Việc lấy mẫu
   diễn ra ngoài luồng request và không thay đổi cách áp dụng deadline.

### Kafka exporter

1. Khi `OBSERVABILITY_KAFKA_EXPORTER_EXPECTED=true`, xem lỗi scrape của target `kafka-exporter` trong Prometheus. Kiểm tra container exporter, kết nối tới broker và log của hai dịch vụ.
2. Khôi phục exporter hoặc broker. Xác nhận target chuyển sang `UP`, cảnh báo đã hết và panel lag có dữ liệu nếu đã có offset.

## Kiểm thử và nghiệm thu

Từ thư mục gốc repo, chạy fixture Prometheus. Fixture mô phỏng nhiều route phát 5xx để kiểm tra một alert có playbook, đồng thời kiểm tra lỗi lẻ, 4xx và probe lỗi đều không phát alert. Các ca outbox kiểm tra broker lỗi kéo dài, lỗi ngắn, event chờ quá lâu và cảnh báo tắt khi phục hồi.

```bash
cd apps/core-service && ./mvnw -B test -Dtest=PrometheusRulesTests
```

Trong stack thử nghiệm, kiểm tra các panel và luồng **Tra cứu trace**. Dùng dữ liệu và traffic thử nghiệm để xem alert HTTP chuyển từ pending sang firing trên Prometheus rồi xuất hiện ở Alertmanager. Kiểm tra phiên ẩn danh Grafana bị yêu cầu đăng nhập, cổng vận hành chỉ bind loopback và endpoint công khai `/actuator/prometheus` trả 404 qua Caddy.
