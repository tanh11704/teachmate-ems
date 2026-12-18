# Triển khai môi trường demo

Môi trường demo duy nhất chạy trên một VPS (4 vCPU, 8 GB RAM, Ubuntu 24.04) bằng Docker Compose. Mỗi lần CI của một push vào `main` thành công, CD publish bộ image của commit đã kiểm thử. Khi bật deploy, CD triển khai lên VPS, smoke test và tự rollback khi an toàn.

## Kiến trúc

```text
Internet ─▶ Caddy :80/:443 (TLS Let's Encrypt)
   auth|teacher|student|parent|admin.teachmate.id.vn ─▶ 5 container nginx (SPA)
   api.teachmate.id.vn ─▶ core-service:8080   (chỉ /api/*, /profile-defaults/*, /actuator/health*)
                                   ├─ postgres, redis, minio          (luôn bật)
                                   ├─ kafka                           (profile events)
                                   └─ OTLP ─▶ prometheus, jaeger ◀─ grafana  (profile observability)
                                                  └─▶ alertmanager
   kafka ─▶ kafka-exporter ─▶ prometheus (profile observability-kafka)
   student.teachmate.id.vn/api/v1/bakt-demo* ─▶ ai-service:8765 (profile bakt-demo, Caddy xác thực qua core-service)
```

- Bộ file trên VPS nằm ở `/home/teachmate/deploy` (GitHub variable `DEPLOY_PATH`), là bản sao của [`infrastructure/deploy/`](../../infrastructure/deploy/) cộng thêm `.env`, `backups/` và `.release/`.
- Chỉ cổng 22, 80 và 443 mở ra Internet. Grafana, Prometheus, Jaeger, Alertmanager và MinIO console chỉ bind `127.0.0.1` và được truy cập qua SSH tunnel.
- `/actuator/prometheus` không public. Core-service đẩy metric sang Prometheus qua OTLP và đẩy trace sang Jaeger.
- Biến `VITE_*` được build sẵn vào image frontend, lấy giá trị từ GitHub Variables. Đổi domain hoặc Google Client ID thì phải build lại image.

## Luồng CD

```text
push main ─▶ CI ─(success)─▶ CD
  prepare         chọn commit đã test (workflow_run.head_sha) và tag sha-<commit>
  publish-images  giữ tag SHA đã có, build và push image còn thiếu kèm SBOM SPDX
                  chạy health check và thử suy luận BAKT trên CPU
  record-release  xác nhận đủ 7 digest và tạo GitHub Release sha-<commit>
  deploy          (chỉ khi DEPLOY_ENABLED=true)
     ├─ chép infrastructure/deploy/ lên /home/teachmate/deploy qua SSH
     ├─ docker login GHCR bằng GITHUB_TOKEN tạm thời của job
     ├─ scripts/deploy.sh: pg_dump ─▶ pull ─▶ đổi IMAGE_TAG ─▶ up --wait
     ├─ smoke test 6 URL qua HTTPS
     └─ lỗi: rollback về tag trước nếu không có migration mới, ngược lại dừng để xử lý tay
```

Mở **Releases → Container images sha-<commit>** để tra link commit, lần chạy CI, tag và tham chiếu theo digest của `core-service`, `ai-service`, `auth-web`, `teacher-web`, `student-web`, `parent-web` và `admin-web`. Job **Record container release** cũng ghi bảng digest vào phần Summary. Để xem SBOM SPDX của image mới, chạy `docker buildx imagetools inspect <image>@<digest> --format '{{json .SBOM}}'`. Image đã phát hành trước khi bật SBOM có thể thiếu dữ liệu này.

Nếu CD thất bại giữa chừng, chạy lại lần CD đã được kích hoạt bởi CI xanh. CD giữ nguyên các tag SHA có revision đúng, build các image còn thiếu và chỉ ghi release sau khi xác nhận đủ bộ. `latest` có thể thay đổi khi build image mới. Dùng `sha-<commit>` để triển khai hoặc rollback và so sánh digest với release note khi cần xác minh nội dung.

Để triển khai lại hoặc rollback thủ công, mở **Actions → CD → Run workflow** trên `main` và nhập tag `sha-<commit>` của bộ image đã publish. Luồng thủ công chỉ redeploy tag đã chọn. Khi cần đổi cấu hình được đóng gói trong web image, release một commit mới qua CI trên `main`.

## 1. Chuẩn bị bên ngoài

### DNS (iNET OnePortal → OneShield → Bản ghi DNS của `teachmate.id.vn`)

| Type | Host | Value  | Bảo vệ |
| ---- | ---- | ------ | ------ |
| A    | `@`  | IP VPS | Tắt    |
| A    | `*`  | IP VPS | Tắt    |

Cột **Bảo vệ** phải để **Tắt** cho cả hai bản ghi. Khi bật, OneShield (proxy/WAF của iNET) đứng giữa người dùng và VPS. Lớp này có thể gây vòng lặp redirect (`ERR_TOO_MANY_REDIRECTS`) hoặc trang 502 của OneShield, và còn chèn script lạ (`/_rum/beacon.js`, `/_osh-cs/widget.js`) vào mọi trang. Caddy đã tự lo HTTPS và HSTS nên không cần lớp này. Nếu buộc phải bật lại, vào **OneShield → Cài đặt SSL/TLS** chọn chế độ kết nối origin bằng HTTPS có kiểm tra chứng chỉ (Full strict), không chọn Flexible.

Kiểm tra: `dig +short teacher.teachmate.id.vn` phải trả về đúng một dòng là IP VPS, không phải các IP `103.x.x.10` của OneShield. `curl -sI https://auth.teachmate.id.vn | grep -i x-osh` không được in ra dòng nào. Caddy tự xin chứng chỉ cho từng subdomain khi có request đầu tiên; `teachmate.id.vn` chuyển hướng sang `teacher.teachmate.id.vn`. `id.vn` nằm trong Public Suffix List nên giới hạn Let's Encrypt và cookie chỉ tính riêng cho `teachmate.id.vn`.

### Resend (gửi email)

1. Tạo tài khoản tại resend.com, vào **Domains → Add domain** và nhập `mail.teachmate.id.vn`.
2. Thêm vào trang quản lý DNS đúng các bản ghi Resend hiển thị (DKIM `TXT`, cùng `MX` và `TXT` SPF cho subdomain gửi), rồi chờ trạng thái **Verified**.
3. Vào **API Keys → Create** với quyền _Sending access_, giới hạn cho domain `mail.teachmate.id.vn`. Dán key vào `SMTP_PASSWORD` trong `.env` trên VPS, không lưu ở nơi khác.

Gói miễn phí giới hạn 100 email/ngày. Muốn đổi nhà cung cấp chỉ cần sửa `SMTP_*`.

### Bật BAKT demo trên VPS

CD build image `teachmate-ai-service` trên GitHub Actions và đưa lên GHCR cùng tag `sha-<commit>` với `student-web`. Image chứa model `bakt-noid-eedi-demo-v1` và ngân hàng câu hỏi. Bundle Eedi dành cho demo bảo vệ đồ án phi thương mại, theo [README của model](../../apps/ai-service/models/bakt-noid-eedi-demo-v1/README.md).

1. Chờ **Container images sha-<commit>** có digest của `teachmate-ai-service`. VPS dùng lại cấu hình SSH và `DEPLOY_ENABLED=true` của CD.
2. Trong `~/deploy/.env`, thêm `bakt-demo` vào `COMPOSE_PROFILES` và để trống `BAKT_DEMO_IMAGE`. Nếu trước đó đã đặt `BAKT_DEMO_IMAGE` để trỏ tới image build tay, xoá giá trị cũ để dùng image GHCR theo `IMAGE_TAG`.
3. Mở **Actions → CD → Run workflow** trên `main` và nhập tag vừa kiểm tra, hoặc để CD triển khai bản phát hành kế tiếp. `docker compose up --wait` kiểm tra model đã tải cùng ngân hàng câu hỏi trước khi đánh dấu deploy thành công.

Cấu hình AI mặc định cho VPS **4 vCPU, 8 GB RAM** là **1 vCPU**, **1 GiB RAM**, 1 worker Uvicorn và 1 luồng cho OpenMP, MKL và OpenBLAS. PyTorch dùng bản CPU. Để giữ RAM cho backend và database, dùng `COMPOSE_PROFILES=events,bakt-demo` khi không cần các dịch vụ quan sát.

Với VPS **4 GB RAM**, có thể thử ở tải demo nhẹ với `BAKT_DEMO_CPUS=0.75` và `BAKT_DEMO_MEMORY_LIMIT=768m`. Nếu chạy chung toàn bộ TeachMate, ưu tiên VPS 8 GB. Các giới hạn RAM của nhóm dịch vụ cơ bản cộng với AI đã vượt 4 GiB, kể cả khi tắt Kafka và các dịch vụ quan sát.

Đăng nhập vào cổng học sinh và mở `/practice`. API cùng origin dùng Bearer token của phiên TeachMate đang hoạt động có quyền `ACCOUNT_READ`. Thử kiểm tra health từ một máy khác bằng token hợp lệ:

```bash
curl -fsS -H "Authorization: Bearer $ACCESS_TOKEN" "https://student.$APP_DOMAIN/api/v1/bakt-demo/health"
```

Health trả `200` với `status: ok`. Bỏ header xác thực sẽ nhận `401`. Xem [OpenAPI BAKT](../../contracts/openapi/bakt-demo.yaml) để gọi predict và practice. Nếu model chưa sẵn sàng, xem `docker compose logs ai-service`. Caddy nhận HTTPS, còn cổng `8765` chỉ nằm trong mạng Docker.

### Google OAuth

1. Vào Google Cloud Console → **APIs & Services → Credentials → Create credentials → OAuth client ID**, chọn loại _Web application_.
2. Ở **Authorized JavaScript origins**, thêm `https://auth.teachmate.id.vn`, `https://teacher.teachmate.id.vn`, `https://student.teachmate.id.vn` và `https://parent.teachmate.id.vn`.
3. Đặt Client ID vào hai nơi: GitHub variable `GOOGLE_CLIENT_ID` (cho frontend) và `GOOGLE_CLIENT_ID` trong `.env` trên VPS (cho backend). Sau đó release một commit mới để build frontend với cấu hình mới.

Khi chưa có Client ID, nút đăng nhập Google tự ẩn.

## 2. Cài VPS lần đầu

Ứng dụng chạy dưới user `teachmate`, không chạy bằng root. Chỉ bước `provision.sh` cần root, và chỉ chạy một lần. Trên host chỉ cài Docker Engine và Compose plugin; Java, Node, PostgreSQL, Nginx… đều nằm trong container.

Từ máy local, ở thư mục gốc repo, chép bộ file vào `/home/teachmate/deploy`:

```bash
scp -r infrastructure/deploy teachmate@<IP>:/home/teachmate/
ssh teachmate@<IP>
```

Trên VPS, chạy `provision.sh` bằng quyền root một lần. Nếu `teachmate` chưa có sudo, chạy `su -` rồi bỏ `sudo` ở đầu lệnh:

```bash
sudo DEPLOY_PUBLIC_KEY="<public key CD>" \
  OWNER_PUBLIC_KEY="<public key máy của bạn>" \
  bash /home/teachmate/deploy/scripts/provision.sh
sudo passwd teachmate                # mật khẩu cho sudo (bỏ qua nếu đã có)
```

`provision.sh` thực hiện:

- Cập nhật hệ thống, đặt múi giờ `Asia/Ho_Chi_Minh`.
- Cài Docker Engine và Compose plugin từ repo chính thức.
- Tạo user `teachmate` thuộc nhóm `docker` (và nhóm `sudo` khi có `OWNER_PUBLIC_KEY`), nạp hai SSH key.
- Thêm swap 2 GB, bật UFW chỉ mở 22/80/443, fail2ban và cập nhật bảo mật tự động.
- Đặt cron backup lúc 02:30.

Đăng xuất rồi đăng nhập lại để nhóm `docker` có hiệu lực:

```bash
ssh teachmate@<IP>
sudo -v                              # kiểm tra sudo trước khi khoá root
docker ps                            # chạy được mà không cần sudo
cd ~/deploy && scripts/init-env.sh
nano .env                            # điền ACME_EMAIL, SMTP_PASSWORD (và GOOGLE_CLIENT_ID nếu đã có)
```

`init-env.sh` sinh mật khẩu và `AUTH_JWT_SECRET` ngay trên VPS. `deploy.sh` từ chối chạy khi còn giá trị `CHANGE_ME` hoặc `SMTP_PASSWORD` còn trống.

Khi `ssh teachmate@<IP>` và `sudo -v` đều chạy được, khoá đăng nhập root và đăng nhập bằng mật khẩu:

```bash
printf 'PermitRootLogin no\nPasswordAuthentication no\n' | sudo tee /etc/ssh/sshd_config.d/99-teachmate.conf
sudo sshd -t && sudo systemctl restart ssh
```

Giữ phiên SSH hiện tại mở và thử đăng nhập ở một cửa sổ khác trước khi thoát. User `teachmate` thuộc nhóm `docker` nên có quyền tương đương root; giữ kín cả hai private key.

## 3. Cấu hình GitHub (Settings → Secrets and variables → Actions)

| Loại     | Tên                  | Giá trị                                                        |
| -------- | -------------------- | -------------------------------------------------------------- |
| Variable | `APP_DOMAIN`         | `teachmate.id.vn`                                        |
| Variable | `GOOGLE_CLIENT_ID`   | Client ID Google (để trống nếu chưa có)                        |
| Variable | `DEPLOY_ENABLED`     | `true` khi VPS đã sẵn sàng; `false` để chỉ publish image       |
| Variable | `DEPLOY_PORT`        | Không bắt buộc, mặc định `22`                                  |
| Variable | `DEPLOY_USER`        | Không bắt buộc, mặc định `teachmate`                           |
| Variable | `DEPLOY_PATH`        | Không bắt buộc, mặc định `/home/teachmate/deploy`              |
| Secret   | `DEPLOY_HOST`        | IP VPS                                                         |
| Secret   | `DEPLOY_SSH_KEY`     | Private key ed25519 tương ứng với `DEPLOY_PUBLIC_KEY`           |
| Secret   | `DEPLOY_KNOWN_HOSTS` | Kết quả `ssh-keyscan -t ed25519 <IP>`, kiểm tra fingerprint     |

GHCR không cần PAT: job deploy đăng nhập cho VPS bằng `GITHUB_TOKEN` tạm thời rồi logout ngay sau đó.

## 4. Release đầu tiên và tạo admin

1. Mở PR `develop → main` và merge bằng **merge commit** (không squash, để hai nhánh không lệch lịch sử). CI chạy xong thì CD tự deploy.
2. Đăng ký tài khoản tại `https://auth.teachmate.id.vn` và xác minh email.
3. Trên VPS: `cd ~/deploy && scripts/grant-system-admin.sh <email>`, rồi đăng nhập `https://admin.teachmate.id.vn`.

## 5. Vận hành

Mọi lệnh chạy dưới user `teachmate` trong `/home/teachmate/deploy`.

| Việc                       | Lệnh                                                                    |
| -------------------------- | ----------------------------------------------------------------------- |
| Trạng thái                 | `docker compose ps`                                                     |
| Log backend                | `docker compose logs -f --tail 200 core-service`                        |
| Bản đang chạy / lịch sử    | `cat .release/current`, `cat .release/history`                          |
| Đổi biến môi trường        | sửa `.env`, rồi `docker compose up -d`                                  |
| Grafana, Jaeger, MinIO     | `ssh -L 3000:localhost:3000 -L 16686:localhost:16686 -L 9002:localhost:9002 teachmate@<IP>` |
| Tắt Kafka/observability    | Xem [cách bật và tắt từng profile](observability.md#vps-demo) |
| Dung lượng                 | `df -h /`, `docker system df`                                           |

Đổi `AUTH_JWT_SECRET` sẽ làm mọi phiên đăng nhập mất hiệu lực. Đổi `POSTGRES_PASSWORD`, `REDIS_PASSWORD` hoặc `MINIO_ROOT_PASSWORD` sau khi đã có dữ liệu thì phải đổi cả trong service tương ứng, vì volume giữ mật khẩu cũ.

### Backup và khôi phục

- `backups/postgres-nightly-*.dump` và `backups/minio-*.tar.gz` được giữ 7 ngày. Mỗi lần deploy tạo thêm `postgres-pre-deploy-*.dump`, giữ 5 bản gần nhất.
- Bản backup đang nằm trên chính VPS. Nên định kỳ chép ra ngoài, ví dụ: `scp teachmate@<IP>:deploy/backups/*.dump .`.

Khôi phục PostgreSQL:

```bash
docker compose stop core-service
docker compose exec -T postgres sh -c 'pg_restore --clean --if-exists -U "$POSTGRES_USER" -d "$POSTGRES_DB"' < backups/<file>.dump
docker compose start core-service
```

### Rollback

- **Bản phát hành cũ dùng image AI cục bộ:** bundle cũ dùng tag `teachmate-ai-service:bakt-demo` theo mặc định. Nếu VPS thiếu image cục bộ, bỏ `bakt-demo` khỏi `COMPOSE_PROFILES` trước khi chạy workflow CD với tag cũ. Bật lại profile khi trở về bản phát hành có image AI trên GHCR.
- **Không có migration mới:** CD tự rollback bằng bundle của bản phát hành trước. Để làm tay, chạy workflow CD với `image_tag` để lấy bundle đúng phiên bản.
- **Có migration mới:** image cũ có thể không chạy được trên schema mới. Ưu tiên sửa tiến (fix forward) bằng commit mới. Nếu bắt buộc quay lại, khôi phục bản `postgres-pre-deploy-*` mới nhất như trên rồi chạy `scripts/deploy.sh <tag cũ>`. Dữ liệu ghi sau thời điểm backup sẽ mất.

### Sự cố thường gặp

| Triệu chứng                         | Kiểm tra                                                                  |
| ----------------------------------- | ------------------------------------------------------------------------- |
| Trình duyệt báo lỗi chứng chỉ        | DNS đã trỏ đúng chưa, cổng 80/443 có mở không, `docker compose logs caddy` |
| Web gọi `localhost:8080`            | Kiểm tra `APP_DOMAIN`, sau đó phát hành commit mới                           |
| Lỗi CORS hoặc redirect khi đăng nhập | `AUTH_ALLOWED_ORIGINS` và `AUTH_*_CALLBACK` trong `.env`                   |
| Không gửi được email                | Domain trên Resend đã Verified chưa, `nc -vz smtp.resend.com 587` từ VPS   |
| `deploy.sh` không healthy           | `docker compose logs core-service`; Flyway lỗi thì xử lý migration trước   |
| `ERR_TOO_MANY_REDIRECTS`, hoặc trang 502 ghi "được bảo vệ bởi Oneshield" | Cột **Bảo vệ** trong OneShield phải là **Tắt** (xem phần DNS). Sau khi tắt, chờ khoảng 5 phút theo TTL, hoặc trên máy mình vào `chrome://net-internals/#dns` → **Clear host cache** |

### Cờ tính năng vận hành

Đặt `FEATURE_FLAG_ENVIRONMENT=DEMO` trên VPS demo, `PRODUCTION` trên production.
Bỏ trống hoặc giá trị không hợp lệ kích hoạt fail-safe OFF. Mỗi deployment chỉ thay đổi DB của nó.
Xem [policy feature flags](../engineering/feature-flags.md).
