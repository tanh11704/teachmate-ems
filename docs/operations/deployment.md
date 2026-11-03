# Triển khai môi trường demo

Môi trường demo duy nhất chạy trên một VPS (4 vCPU, 8 GB RAM, Ubuntu 24.04) bằng Docker Compose. Mỗi commit vào `main` đã qua CI sẽ được build image, deploy, smoke test và tự rollback khi an toàn.

## Kiến trúc

```text
Internet ─▶ Caddy :80/:443 (TLS Let's Encrypt)
   auth|teacher|student|parent|admin.teachmate.phuocanh.me ─▶ 5 container nginx (SPA)
   api.teachmate.phuocanh.me ─▶ core-service:8080   (chỉ /api/*, /profile-defaults/*, /actuator/health*)
                                   ├─ postgres, redis, minio          (luôn bật)
                                   ├─ kafka                           (profile events)
                                   └─ OTLP ─▶ prometheus, jaeger ◀─ grafana  (profile observability)
```

- Bộ file trên VPS nằm ở `/opt/teachmate`, là bản sao của [`infrastructure/deploy/`](../../infrastructure/deploy/) cộng thêm `.env`, `backups/` và `.release/`.
- Chỉ cổng 22, 80 và 443 mở ra Internet. Grafana, Prometheus, Jaeger và MinIO console chỉ bind `127.0.0.1` và được truy cập qua SSH tunnel.
- `/actuator/prometheus` không public. Core-service đẩy metric sang Prometheus qua OTLP và đẩy trace sang Jaeger.
- Biến `VITE_*` được build sẵn vào image frontend, lấy giá trị từ GitHub Variables. Đổi domain hoặc Google Client ID thì phải build lại image.

## Luồng CD

```text
push main ─▶ CI ─(success)─▶ CD
  prepare         chọn commit đã test (workflow_run.head_sha) và tag sha-<commit>
  publish-images  build 6 image, push ghcr.io/tanh11704/teachmate-*:sha-<commit> và :latest
  deploy          (chỉ khi DEPLOY_ENABLED=true)
     ├─ chép infrastructure/deploy/ lên /opt/teachmate qua SSH
     ├─ docker login GHCR bằng GITHUB_TOKEN tạm thời của job
     ├─ scripts/deploy.sh: pg_dump ─▶ đổi IMAGE_TAG ─▶ pull ─▶ up --wait
     ├─ smoke test 6 URL qua HTTPS
     └─ lỗi: rollback về tag trước nếu không có migration mới, ngược lại dừng để xử lý tay
```

Chạy lại hoặc rollback thủ công: **Actions → CD → Run workflow** trên `main`, điền `image_tag = sha-<commit>` (bỏ trống thì build và deploy `main` hiện tại).

## 1. Chuẩn bị bên ngoài

### DNS (Namecheap → Advanced DNS)

| Type     | Host          | Value  |
| -------- | ------------- | ------ |
| A Record | `*.teachmate` | IP VPS |

Kiểm tra: `dig +short teacher.teachmate.phuocanh.me` phải trả về IP VPS. Caddy tự xin chứng chỉ cho từng subdomain khi có request đầu tiên.

### Resend (gửi email)

1. Tạo tài khoản tại resend.com, vào **Domains → Add domain** và nhập `mail.phuocanh.me`.
2. Thêm vào Namecheap đúng các bản ghi Resend hiển thị (DKIM `TXT`, cùng `MX` và `TXT` SPF cho subdomain gửi), rồi chờ trạng thái **Verified**.
3. Vào **API Keys → Create** với quyền _Sending access_, giới hạn cho domain `mail.phuocanh.me`. Dán key vào `SMTP_PASSWORD` trong `.env` trên VPS, không lưu ở nơi khác.

Gói miễn phí giới hạn 100 email/ngày. Muốn đổi nhà cung cấp chỉ cần sửa `SMTP_*`.

### Google OAuth

1. Vào Google Cloud Console → **APIs & Services → Credentials → Create credentials → OAuth client ID**, chọn loại _Web application_.
2. Ở **Authorized JavaScript origins**, thêm `https://auth.teachmate.phuocanh.me`, `https://teacher.teachmate.phuocanh.me`, `https://student.teachmate.phuocanh.me` và `https://parent.teachmate.phuocanh.me`.
3. Đặt Client ID vào hai nơi: GitHub variable `GOOGLE_CLIENT_ID` (cho frontend) và `GOOGLE_CLIENT_ID` trong `.env` trên VPS (cho backend). Sau đó chạy lại CD để build lại frontend.

Khi chưa có Client ID, nút đăng nhập Google tự ẩn.

## 2. Cài VPS lần đầu

Từ máy local, ở thư mục gốc repo:

```bash
scp -r infrastructure/deploy root@<IP>:/root/teachmate-deploy
ssh root@<IP>
```

Trên VPS (root):

```bash
DEPLOY_PUBLIC_KEY="<public key CD>" bash /root/teachmate-deploy/scripts/provision.sh
cp -r /root/teachmate-deploy/. /opt/teachmate/ && chown -R deploy:deploy /opt/teachmate
su - deploy
cd /opt/teachmate && scripts/init-env.sh
nano .env    # điền ACME_EMAIL, SMTP_PASSWORD (và GOOGLE_CLIENT_ID nếu đã có)
```

`provision.sh` cài Docker từ repo chính thức, tạo user `deploy` (thuộc nhóm `docker`), swap 2 GB, UFW (22/80/443), fail2ban, cập nhật bảo mật tự động và cron backup lúc 02:30. `init-env.sh` sinh mật khẩu, `AUTH_JWT_SECRET` ngay trên VPS. `deploy.sh` sẽ từ chối chạy khi còn giá trị `CHANGE_ME` hoặc `SMTP_PASSWORD` còn trống.

User `deploy` thuộc nhóm `docker` nên có quyền tương đương root. Chỉ dùng key của CD cho user này.

## 3. Cấu hình GitHub (Settings → Secrets and variables → Actions)

| Loại     | Tên                  | Giá trị                                                        |
| -------- | -------------------- | -------------------------------------------------------------- |
| Variable | `APP_DOMAIN`         | `teachmate.phuocanh.me`                                        |
| Variable | `GOOGLE_CLIENT_ID`   | Client ID Google (để trống nếu chưa có)                        |
| Variable | `DEPLOY_ENABLED`     | `true` khi VPS đã sẵn sàng; `false` để chỉ publish image       |
| Variable | `DEPLOY_PORT`        | Không bắt buộc, mặc định `22`                                  |
| Secret   | `DEPLOY_HOST`        | IP VPS                                                         |
| Secret   | `DEPLOY_SSH_KEY`     | Private key ed25519 tương ứng với `DEPLOY_PUBLIC_KEY`           |
| Secret   | `DEPLOY_KNOWN_HOSTS` | Kết quả `ssh-keyscan -t ed25519 <IP>`, kiểm tra fingerprint     |

GHCR không cần PAT: job deploy đăng nhập cho VPS bằng `GITHUB_TOKEN` tạm thời rồi logout ngay sau đó.

## 4. Release đầu tiên và tạo admin

1. Mở PR `develop → main` và merge bằng **merge commit** (không squash, để hai nhánh không lệch lịch sử). CI chạy xong thì CD tự deploy.
2. Đăng ký tài khoản tại `https://auth.teachmate.phuocanh.me` và xác minh email.
3. Trên VPS: `cd /opt/teachmate && scripts/grant-system-admin.sh <email>`, rồi đăng nhập `https://admin.teachmate.phuocanh.me`.

## 5. Vận hành

Mọi lệnh chạy dưới user `deploy` trong `/opt/teachmate`.

| Việc                       | Lệnh                                                                    |
| -------------------------- | ----------------------------------------------------------------------- |
| Trạng thái                 | `docker compose ps`                                                     |
| Log backend                | `docker compose logs -f --tail 200 core-service`                        |
| Bản đang chạy / lịch sử    | `cat .release/current`, `cat .release/history`                          |
| Đổi biến môi trường        | sửa `.env`, rồi `docker compose up -d`                                  |
| Grafana, Jaeger, MinIO     | `ssh -L 3000:localhost:3000 -L 16686:localhost:16686 -L 9002:localhost:9002 deploy@<IP>` |
| Tắt Kafka/observability    | bỏ profile khỏi `COMPOSE_PROFILES` và đặt `KAFKA_PUBLISHER_ENABLED=false`, `OTLP_*_ENABLED=false` |
| Dung lượng                 | `df -h /`, `docker system df`                                           |

Đổi `AUTH_JWT_SECRET` sẽ làm mọi phiên đăng nhập mất hiệu lực. Đổi `POSTGRES_PASSWORD`, `REDIS_PASSWORD` hoặc `MINIO_ROOT_PASSWORD` sau khi đã có dữ liệu thì phải đổi cả trong service tương ứng, vì volume giữ mật khẩu cũ.

### Backup và khôi phục

- `backups/postgres-nightly-*.dump` và `backups/minio-*.tar.gz` được giữ 7 ngày. Mỗi lần deploy tạo thêm `postgres-pre-deploy-*.dump`, giữ 5 bản gần nhất.
- Bản backup đang nằm trên chính VPS. Nên định kỳ chép ra ngoài, ví dụ: `scp deploy@<IP>:/opt/teachmate/backups/*.dump .`.

Khôi phục PostgreSQL:

```bash
docker compose stop core-service
docker compose exec -T postgres sh -c 'pg_restore --clean --if-exists -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < backups/<file>.dump
docker compose start core-service
```

### Rollback

- **Không có migration mới:** CD tự rollback. Làm tay bằng `scripts/deploy.sh $(cat .release/previous)` hoặc chạy workflow CD với `image_tag`.
- **Có migration mới:** image cũ có thể không chạy được trên schema mới. Ưu tiên sửa tiến (fix forward) bằng commit mới. Nếu bắt buộc quay lại, khôi phục bản `postgres-pre-deploy-*` mới nhất như trên rồi chạy `scripts/deploy.sh <tag cũ>`. Dữ liệu ghi sau thời điểm backup sẽ mất.

### Sự cố thường gặp

| Triệu chứng                         | Kiểm tra                                                                  |
| ----------------------------------- | ------------------------------------------------------------------------- |
| Trình duyệt báo lỗi chứng chỉ        | DNS đã trỏ đúng chưa, cổng 80/443 có mở không, `docker compose logs caddy` |
| Web gọi `localhost:8080`            | GitHub variable `APP_DOMAIN` thiếu khi build, cần chạy lại CD              |
| Lỗi CORS hoặc redirect khi đăng nhập | `AUTH_ALLOWED_ORIGINS` và `AUTH_*_CALLBACK` trong `.env`                   |
| Không gửi được email                | Domain trên Resend đã Verified chưa, `nc -vz smtp.resend.com 587` từ VPS   |
| `deploy.sh` không healthy           | `docker compose logs core-service`; Flyway lỗi thì xử lý migration trước   |
