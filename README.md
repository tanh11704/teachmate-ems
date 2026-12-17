# TeachMate EMS

TeachMate EMS là nền tảng quản lý học tập và đánh giá, được tổ chức theo monorepo. Backend sử dụng Java/Spring Boot; frontend gồm ba ứng dụng React độc lập dành cho giáo viên, học sinh và phụ huynh.

## Công nghệ chính

- Java 21, Spring Boot 4.1, Spring Modulith, Spring Security
- PostgreSQL, Redis, Flyway, Testcontainers
- Micrometer, OpenTelemetry tracing, Prometheus metrics, ECS JSON logs
- React 19, TypeScript, Vite 7, Tailwind CSS 4
- pnpm workspace
- Docker hoặc OrbStack

## Cấu trúc repository

```text
teachmate-ems/
├── apps/
│   ├── core-service/          # Backend Spring Boot
│   ├── teacher-web/           # Web giáo viên, port 5173
│   ├── student-web/           # Web học sinh, port 5174
│   ├── parent-web/            # Web phụ huynh, port 5175
│   ├── admin-web/             # Web quản trị hệ thống, port 5177
│   ├── ai-service/            # AI service, đang phát triển
│   └── analytics-worker/      # Analytics worker, đang phát triển
├── packages/
│   ├── api-client/            # API client dùng chung
│   ├── auth/                  # Tiện ích xác thực dùng chung
│   ├── shared-types/          # TypeScript types dùng chung
│   ├── ui/                    # UI primitives dùng chung
│   └── shared-config/         # Cấu hình TypeScript dùng chung
├── contracts/
│   ├── openapi/               # REST API contracts
│   ├── asyncapi/              # Event contracts
│   └── schemas/events/        # Event schemas/catalog
├── infrastructure/            # Docker và cấu hình hạ tầng
├── docs/                      # SRS, kiến trúc, ADR và kế hoạch
├── diagrams/                  # Sơ đồ kiến trúc
├── package.json
├── pnpm-workspace.yaml
└── Makefile
```

## Yêu cầu môi trường

- JDK 21
- Node.js 22 trở lên
- pnpm 10
- Docker Desktop hoặc OrbStack đang chạy
- Git

Kiểm tra môi trường:

```bash
java -version
node --version
pnpm --version
docker version
```

Nếu máy chưa có pnpm:

```bash
npm install --global pnpm@10.17.1
```

### Chuẩn bị theo hệ điều hành

Trên macOS, `make` có sẵn sau khi cài Xcode Command Line Tools:

```bash
xcode-select --install
```

Trên Windows, cài GNU Make bằng `winget`:

```powershell
winget install GnuWin32.Make
```

Sau khi cài, thêm `C:\Program Files (x86)\GnuWin32\bin` vào biến môi trường `Path`, đóng và mở lại terminal, rồi kiểm tra:

```powershell
make --version
java -version
javac -version
```

`java` và `javac` phải cùng là phiên bản 21. Nếu `JAVA_HOME` đã trỏ tới JDK 21 nhưng terminal vẫn chọn Java cũ, đặt `%JAVA_HOME%\bin` lên trước các đường dẫn Java khác trong `Path`. Không cần cài WSL; script local tự chọn `mvnw.cmd` và Windows command shell, còn macOS/Linux tiếp tục dùng `./mvnw`.

### Line endings trên Windows và clone hiện có

`.gitattributes` ở root dùng `* text=auto eol=lf` để checkout file text với LF, kể cả khi Git có `core.autocrlf=true`, tránh lỗi line endings trong Prettier và Spotless. File binary không bị chuyển đổi. Ngoại lệ `*.cmd` trong `apps/core-service/.gitattributes` vẫn dùng CRLF cho Maven Wrapper trên Windows. Đặt IDE lưu file text với LF; Git không tự sửa line endings ngay khi IDE lưu file.

Clone mới tự áp dụng cấu hình này. Với clone hiện có, sau khi cập nhật nhánh chứa `.gitattributes`, hãy commit hoặc stash toàn bộ thay đổi local (kể cả file untracked cần giữ). Chỉ tiếp tục khi `git status --short` không có output. Chạy tại root:

```bash
git status --short
git add --renormalize .
git diff --cached --stat
git diff --cached --check
```

`git add --renormalize .` chuẩn hóa các file đã được Git theo dõi trong index. Nếu có diff staged do chuẩn hóa, review trước khi commit; không trộn thay đổi nghiệp vụ vào diff này. Lệnh này không ghi lại working tree: nếu file trên đĩa vẫn dùng CRLF, hãy clone lại repository vào thư mục mới và checkout nhánh chứa `.gitattributes`, rồi chạy `make check` trong clone mới. Giữ clone cũ đến khi đã chuyển đủ thay đổi local cần giữ. Khi khôi phục thay đổi đã lưu, đặt IDE dùng LF và kiểm tra conflict nếu có.

## Khởi động local trong một lệnh

```bash
git clone <repository-url>
cd teachmate-ems
make dev
```

Lệnh này tạo `.env` với mật khẩu PostgreSQL, Redis và MinIO ngẫu nhiên (chỉ khi chưa có), tạo cấu hình backend local không được Git theo dõi, cài dependency đúng phiên bản lockfile, đợi PostgreSQL, Redis và MinIO sẵn sàng rồi chạy backend cùng các web. `make dev` bật hai profile Compose `cache` (Redis) và `objects` (MinIO). MinIO lưu ảnh từ trình soạn câu hỏi, ảnh đại diện tài khoản và logo tổ chức. Nếu MinIO không chạy, các lượt tải ảnh lên sẽ thất bại.

Truy cập backend tại `http://localhost:8080`, auth web tại `http://localhost:5176`, teacher web tại `http://localhost:5173`, student web tại `http://localhost:5174`, parent web tại `http://localhost:5175` và admin web tại `http://localhost:5177`.

Nhấn `Ctrl+C` để dừng các ứng dụng. `make down` dừng các container và giữ mọi volume, gồm `teachmate_teachmate-minio-data`, nên ảnh đã tải lên vẫn còn. `make reset` xóa volume này cùng dữ liệu local khác. Xem [Hạ tầng local](#hạ-tầng-local).

Yêu cầu: JDK 21, Node.js 22+, pnpm 10.17.1, Docker Compose và Docker engine đang chạy. Nếu máy chưa có pnpm, chạy `corepack enable` hoặc cài phiên bản được khai báo trong `package.json`. Các hướng dẫn kỹ thuật được tập trung tại [mục lục tài liệu](docs/README.md).

`pnpm install --frozen-lockfile` tại thư mục gốc cài dependency cho cả ba web và liên kết các package nội bộ trong `packages/`. Backend dùng Maven Wrapper nên không cần cài Maven riêng; dependency Java được tải trong lần chạy đầu tiên.

Backend có health, metrics và trace/correlation ID; cấu hình vận hành được nhóm trong [tài liệu operations](docs/operations/devops-mlops.md).

### Hạ tầng local

`make dev` (qua `make setup`) và `make dev-infra` chạy Compose với `--profile cache --profile objects` để khởi động PostgreSQL, Redis và MinIO. Khi MinIO khởi động, Compose tạo volume dữ liệu nếu chưa có hoặc dùng lại volume hiện có. Với tên project Compose mặc định `teachmate`, volume này có tên `teachmate_teachmate-minio-data`.

| Service                     | Profile               | Target bật                                                             | Dùng để làm gì                                                                           |
| --------------------------- | --------------------- | ---------------------------------------------------------------------- | ---------------------------------------------------------------------------------------- |
| PostgreSQL                  | Luôn bật              | `make dev`, `make dev-infra`, `make stack`, `make stack-observability` | Lưu dữ liệu nghiệp vụ                                                                    |
| Redis                       | `cache`               | `make dev`, `make dev-infra`, `make stack`, `make stack-observability` | Lưu rate-limit counter dùng chung                                                        |
| MinIO                       | `objects`             | `make dev`, `make dev-infra`, `make stack`, `make stack-observability` | Lưu ảnh câu hỏi và ảnh hồ sơ; bucket `teachmate-profile-media` tự tạo khi upload lần đầu |
| Kafka                       | `events`              | `make stack`, `make stack-observability`                               | Transactional outbox                                                                     |
| Prometheus, Grafana, Jaeger | `observability`       | `make stack-observability`                                             | Metrics, dashboard và tracing                                                            |
| Alertmanager                | `observability`       | `make stack-observability`                                             | Xem và định tuyến cảnh báo                                                               |
| Kafka exporter              | `observability-kafka` | `make stack-observability`                                             | Đo lag consumer group Kafka                                                              |
| ClickHouse                  | `analytics`           | Chưa có target bật                                                     | Chưa dùng ở runtime                                                                      |
| OpenSearch                  | `search`              | Chưa có target bật                                                     | Chưa dùng ở runtime                                                                      |

| Lệnh                               | Tác dụng                                                                                                                    |
| ---------------------------------- | --------------------------------------------------------------------------------------------------------------------------- |
| `make dev`                         | Khởi động PostgreSQL, Redis và MinIO rồi chạy backend cùng các web                                                          |
| `make dev-infra`                   | Khởi động PostgreSQL, Redis và MinIO                                                                                        |
| `make stack`                       | Khởi động PostgreSQL, Redis, MinIO và Kafka                                                                                 |
| `make stack-observability`         | Khởi động stack có Kafka, MinIO và bộ observability                                                                         |
| `make down` hoặc `make stack-down` | Dừng mọi container của project và giữ mọi volume, gồm `teachmate_teachmate-minio-data`, nên ảnh đã tải lên vẫn còn          |
| `make reset`                       | Chạy `down -v` với mọi profile và **xóa toàn bộ volume dữ liệu local**, gồm MinIO, ClickHouse và OpenSearch nếu đã được tạo |

Xem [hướng dẫn giám sát](docs/operations/observability.md) để bật xuất metric và trace từ backend local, mở dashboard và thử cảnh báo.

**Cảnh báo:** `make reset` làm mất dữ liệu database và ảnh đã upload trong `teachmate_teachmate-minio-data`. Với project mặc định `teachmate`, lệnh cũng xóa các volume sau nếu đã được tạo: `teachmate_teachmate-postgres-data`, `teachmate_teachmate-redis-data`, `teachmate_teachmate-kafka-data`, `teachmate_teachmate-prometheus-data`, `teachmate_teachmate-grafana-data`, `teachmate_teachmate-alertmanager-data`, `teachmate_teachmate-clickhouse-data` và `teachmate_teachmate-opensearch-data`. Chỉ chạy khi không có dữ liệu cần giữ.

Để chỉ xóa ảnh trong MinIO, xóa container MinIO rồi xóa riêng volume của nó (mọi ảnh đã upload sẽ mất):

```bash
docker compose --env-file .env -f infrastructure/compose.yaml --profile objects rm -sf minio
docker volume rm teachmate_teachmate-minio-data
```

Chạy lại `make dev-infra` để tạo lại MinIO. Metadata ảnh trong PostgreSQL vẫn còn nếu chỉ xóa volume MinIO.

MinIO console mặc định tại <http://localhost:9002>, user `teachmate-local`; lấy mật khẩu từ `MINIO_ROOT_PASSWORD` trong `.env`. Có thể dùng console để xem ảnh đã upload. Backend dùng MinIO API tại <http://localhost:9001>.

Volume giữ mật khẩu cũ. Xóa `.env` nhưng giữ volume có thể khiến PostgreSQL/MinIO không đăng nhập được sau khi bootstrap sinh mật khẩu mới. Nếu muốn làm lại từ đầu và không cần giữ dữ liệu, dùng `make reset` rồi `make dev-infra`.

## Cài dependency cho từng web

Khi chỉ muốn cài một ứng dụng cụ thể:

```bash
# Teacher Web
pnpm --filter @teachmate/teacher-web install

# Student Web
pnpm --filter @teachmate/student-web install

# Parent Web
pnpm --filter @teachmate/parent-web install
```

Thêm thư viện runtime cho từng web:

```bash
pnpm --filter @teachmate/teacher-web add <package-name>
pnpm --filter @teachmate/student-web add <package-name>
pnpm --filter @teachmate/parent-web add <package-name>
```

Thêm thư viện development:

```bash
pnpm --filter @teachmate/teacher-web add --save-dev <package-name>
```

Thêm thư viện vào package dùng chung:

```bash
pnpm --filter @teachmate/ui add <package-name>
pnpm --filter @teachmate/api-client add <package-name>
```

Không chạy `npm install` riêng bên trong từng thư mục web vì project sử dụng một `pnpm-lock.yaml` chung ở thư mục gốc.

## Chạy project ở môi trường local

### 1. Khởi động Docker

Backend local có hai cách dùng PostgreSQL: Docker Compose cho database giữ dữ liệu giữa các lần chạy, hoặc Testcontainers cho phiên chạy tạm thời. `make dev-infra` khởi động cả Redis và MinIO cùng PostgreSQL trong Docker Compose. Bảo đảm Docker Desktop hoặc OrbStack đang chạy.

`make bootstrap` tạo `.env` và `application-local.yaml` nếu cần. `make dev` tự gọi bước này. Không commit hai file này. Xem [kiến trúc dữ liệu](docs/architecture/data-event-api.md) để biết thêm chi tiết.

### 2. Chạy backend

Với hạ tầng Compose (PostgreSQL, Redis, MinIO), từ thư mục gốc:

```bash
make dev-infra
make backend
```

Backend chạy tại <http://localhost:8080>; Flyway tự chạy migration khi khởi động. Nếu muốn dùng PostgreSQL tạm thời từ Testcontainers thay vì Compose:

```bash
cd apps/core-service
./mvnw spring-boot:test-run \
  -Dspring-boot.run.main-class=com.ems.teachmate.TestTeachMateApplication
```

`TestTeachMateApplication` chỉ khởi động một PostgreSQL Testcontainer. Để tải ảnh lên, chạy MinIO riêng từ thư mục gốc bằng `docker compose --env-file .env -f infrastructure/compose.yaml --profile objects up -d --wait minio` và truyền `MINIO_ROOT_USER` cùng `MINIO_ROOT_PASSWORD` từ `.env` vào môi trường chạy backend hoặc cấu hình thông tin xác thực tương ứng trong `application-local.yaml` khi dùng profile `local`. Nếu MinIO không chạy hoặc thông tin xác thực không khớp, các lượt tải ảnh lên sẽ thất bại.

Nhấn `Ctrl+C` để dừng backend; PostgreSQL Testcontainer sẽ được thu hồi. Không chạy hai cách cùng lúc trên cùng cổng backend.

Chương trình chuẩn Toán 12 và Sinh 12 được nạp vào **bản nháp** khi bật
`teachmate.curriculum.taxonomy-seed.enabled: true` trong `application-local.yaml` (file mẫu đã bật;
file local tạo trước TM-160 cần thêm tay). Seed chạy lại không nhân bản và không ghi đè chỉnh sửa
của admin. Giáo viên chỉ thấy sau khi admin phát hành ở admin web, mục “Chương trình chuẩn”; xem
[quyền admin](docs/engineering/role-based-access-control.md#quản-trị-chương-trình-chuẩn-tm-160) và
[mô hình phiên bản](docs/engineering/curriculum-knowledge-graph.md#taxonomy-nền-tảng-tm-160).

Cũng có thể chạy `TestTeachMateApplication` trực tiếp trong IntelliJ IDEA.

### 3. Chạy từng frontend

Mở terminal mới tại thư mục gốc.

```bash
# ExamTwin Identity: http://localhost:5176
pnpm dev:auth

# Teacher Web: http://localhost:5173
pnpm dev:teacher

# Student Web: http://localhost:5174
pnpm dev:student

# Parent Web: http://localhost:5175
pnpm dev:parent
```

Ba portal sẽ tự chuyển người dùng chưa đăng nhập đến ExamTwin Identity. Sau khi xác thực,
hệ thống chuyển thẳng đến portal duy nhất mà tài khoản có quyền truy cập hoặc hiển thị màn hình
chọn portal khi tài khoản có nhiều nhóm quyền.

Quyền truy cập được cấp theo membership của từng workspace và được kiểm tra ở cả API lẫn route
frontend. Xem [ma trận role và quy tắc RBAC](docs/engineering/role-based-access-control.md).

### 4. Chạy đồng thời cả bốn frontend

```bash
pnpm --parallel --filter './apps/*-web' dev
```

Để chạy toàn bộ hệ thống local, sử dụng `make dev` tại thư mục gốc.

## Biến môi trường frontend

Biến mặc định trong `.env.example`:

```dotenv
VITE_API_BASE_URL=http://localhost:8080
VITE_AUTH_WEB_URL=http://localhost:5176
```

Khi một web cần cấu hình riêng, tạo file `.env.local` bên trong ứng dụng đó:

```text
apps/teacher-web/.env.local
apps/student-web/.env.local
apps/parent-web/.env.local
apps/auth-web/.env.local
```

Chỉ biến bắt đầu bằng `VITE_` mới được Vite đưa vào frontend. Không lưu secret, mật khẩu database hoặc private key trong biến môi trường frontend.

## Kiểm tra và build

```bash
# Backend với PostgreSQL Testcontainer
cd apps/core-service
./mvnw test

# Quay lại thư mục gốc trước khi chạy các lệnh frontend
cd ../..

# Build, type-check và lint cả bốn web
pnpm build:web
pnpm typecheck:web
pnpm lint:web
```

Build hoặc kiểm tra riêng một web:

```bash
pnpm --filter @teachmate/teacher-web build
pnpm --filter @teachmate/teacher-web typecheck
pnpm --filter @teachmate/teacher-web lint
```

## Hướng dẫn phát triển frontend

Mỗi web được tổ chức theo feature:

```text
src/
├── app/
│   ├── layouts/       # Layout cấp ứng dụng
│   ├── router/        # Route definitions và route guards
│   └── styles/        # Global styles và theme riêng
├── features/          # Các vertical slice nghiệp vụ
├── widgets/           # Khối giao diện kết hợp nhiều feature
├── shared/            # Thành phần chỉ dùng trong web hiện tại
└── main.tsx
```

Khi một feature lớn dần, sử dụng cấu trúc:

```text
features/assessment-authoring/
├── api/
├── components/
├── hooks/
├── model/
├── pages/
└── index.ts
```

Quy ước frontend:

- Component chỉ thuộc một nghiệp vụ phải nằm trong feature tương ứng.
- Component thực sự dùng chung giữa ba web mới đưa vào `packages/ui`.
- Kiểu dữ liệu dùng chung đặt trong `packages/shared-types`.
- Mã gọi backend dùng chung đặt trong `packages/api-client`.
- Không gọi `fetch` trực tiếp từ page/component; đặt việc giao tiếp API trong lớp `api` hoặc API client.
- Teacher, student và parent web giữ layout/theme riêng, không chia sẻ màn hình nghiệp vụ nguyên khối.

## Hướng dẫn phát triển backend

Backend nằm tại `apps/core-service` và được định hướng theo bounded context, DDD và Clean Architecture.

```text
<bounded-context>/
├── domain/
│   ├── model/
│   ├── event/
│   └── service/
├── application/
│   ├── port/in/
│   ├── port/out/
│   └── service/
├── adapter/
│   ├── in/web/
│   └── out/persistence/
└── config/
```

Chiều phụ thuộc bắt buộc:

```text
adapter -> application -> domain
```

Quy ước backend:

- Domain model không phụ thuộc Spring, JPA, REST DTO hoặc Kafka.
- Không dùng JPA entity làm response DTO.
- Module không truy cập trực tiếp repository hoặc bảng của module khác.
- Thay đổi database phải được tạo thành Flyway migration trong `src/main/resources/db/migration`.
- Integration test sử dụng Testcontainers.
- API và event public cần được cập nhật trong `contracts/`.

## Các lệnh Make hiện có

```bash
make teacher-web
make student-web
make parent-web
make build-web
make test-backend
make format
make check
make dev
make dev-infra
make backend
make stack
make stack-observability
make stack-down
make down
make reset
```

`make backend` chạy với profile `local` và kết nối PostgreSQL mặc định trên `localhost:5432`. `make down` giữ mọi volume, gồm `teachmate_teachmate-minio-data`. `make reset` xóa toàn bộ volume dữ liệu local, gồm volume chứa ảnh MinIO.

## CI/CD

GitHub Actions được chia thành hai workflow:

- `CI` chạy khi push lên bất kỳ branch nào và khi mở/cập nhật pull request.
- `CD` chỉ chạy sau khi CI của một commit được push lên `main` hoàn tất thành công.

CI kiểm tra:

- Compose config cho stack mặc định và tất cả profile; OpenAPI/event contracts và Prettier.
- ESLint, TypeScript type-check, Vitest và production build cho cả ba web; Vitest cũng kiểm tra các package dùng chung.
- Spotless/Google Java Format cho backend.
- Maven `verify` (unit/integration tests và package) với PostgreSQL Testcontainers.

`develop` và `main` yêu cầu ba status checks `Compose contracts`, `Frontend quality` và `Backend quality` thành công trước khi merge; xem [tài liệu quality](docs/README.md#quality).

Format code trước khi commit:

```bash
pnpm format
cd apps/core-service && ./mvnw spotless:apply
```

Chạy các quality gates tương đương CI ở local (cần Docker cho Testcontainers):

```bash
make check
```

Sau khi CI cho lần push vào `main` thành công, CD publish sáu image lên GitHub Container Registry theo đúng commit đã kiểm thử:

```text
ghcr.io/<github-owner>/teachmate-{core-service,auth-web,teacher-web,student-web,parent-web,admin-web}:sha-<commit-sha>
```

GitHub Release `sha-<commit-sha>` ghi link commit, lần chạy CI và digest của cả sáu image. Image mới có SBOM SPDX từ BuildKit. CD giữ nguyên các tag SHA đã publish khi chạy lại. Deploy và rollback dùng tag SHA, còn `latest` là tag tham khảo có thể thay đổi. Bước deploy chạy khi GitHub variable `DEPLOY_ENABLED=true`. Xem cấu hình và quy trình kiểm tra digest trong [hướng dẫn triển khai](docs/operations/deployment.md#luồng-cd).

## Tài liệu liên quan

- Hướng dẫn đóng góp, coding và Jira: `CONTRIBUTING.md`
- Mục lục tài liệu: `docs/README.md`
- Kiến trúc: `docs/architecture/system-architecture.md`
- SRS: `docs/product/software-requirements.md`
- Danh mục chức năng và mức ưu tiên: `docs/product/FEATURE_INVENTORY.md`
- ADR: `docs/adr/`
- OpenAPI: `contracts/openapi/`
- REST API và error model: `contracts/openapi/openapi-skeleton.yaml`
- Dữ liệu, event và API: `docs/architecture/data-event-api.md`
- Event contracts: `contracts/asyncapi/` và `contracts/schemas/events/`
- Contract test suite: `docs/quality/contract-test-suite.md`
- Quy tắc event envelope và schema: `contracts/asyncapi/domain-events.yaml`
