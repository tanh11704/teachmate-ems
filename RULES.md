# TeachMate EMS Code Rules

Tài liệu này định nghĩa các quy ước kỹ thuật bắt buộc cho toàn bộ monorepo. Mọi code mới và code được sửa phải tuân thủ các quy tắc dưới đây. Quy trình nhận việc, branch, pull request và Jira được mô tả tại [CONTRIBUTING.md](CONTRIBUTING.md).

## 1. Nguyên tắc chung

- Phát triển theo **feature end-to-end**: contract, backend, frontend, database, kiểm thử và tài liệu liên quan nằm trong cùng phạm vi Story.
- Ưu tiên code dễ đọc, hành vi rõ ràng và test được. Không tạo abstraction, interface hoặc shared package khi chỉ có một use case và chưa có boundary cần thay thế.
- Không hardcode secret, credential, URL môi trường, tenant ID, workspace ID hoặc dữ liệu cá nhân. Dùng biến môi trường và cập nhật `.env.example` bằng giá trị giả an toàn.
- Không commit `.env`, build output, IDE metadata, `node_modules`, log, token hoặc file chứa dữ liệu thật.
- Message trả về người dùng, validation và business exception phải bằng tiếng Việt. Code, identifier, API field, database object và commit message dùng tiếng Anh.
- Thời gian lưu và trao đổi qua API/event dùng UTC/ISO 8601. Múi giờ hiển thị mặc định của hệ thống là `Asia/Ho_Chi_Minh`.
- Không sửa file ngoài phạm vi chỉ để format hoặc refactor. Mỗi PR phải nhỏ đủ để review và luôn giữ project build được.

## 2. Git và commit

- Tạo branch từ `develop` mới nhất: `feature/TM-<id>-<slug>`, `fix/TM-<id>-<slug>`, `docs/<slug>` hoặc `chore/<slug>`.
- Không push trực tiếp lên `develop` hoặc `main`.
- Rebase với `origin/develop` trước khi xin review cuối; xử lý conflict và chạy lại checks sau rebase.
- Commit theo Conventional Commits và module, không dùng Jira ID làm scope:
  - `feat(identity): add Google sign-in`
  - `fix(classroom): enforce tenant boundary`
  - `test(media): cover replacement cleanup`
  - `docs(api): document error envelope`
- Không gom thay đổi không liên quan vào một commit. Không rewrite lịch sử branch dùng chung nếu chưa thống nhất; khi cần, dùng `--force-with-lease`, không dùng `--force`.

## 3. Cấu trúc feature và dependency

Backend đặt trong bounded context tương ứng:

```text
<context>/
├── domain/
│   ├── model/
│   └── exception/
├── application/
│   ├── command/
│   ├── query/
│   ├── port/in/
│   ├── port/out/
│   └── service/
├── infrastructure/
│   ├── config/
│   ├── persistence/jpa/{entity,mapper,repository,adapter}/
│   ├── messaging/
│   └── security/
└── presentation/
    ├── controller/
    └── exception/
```

Hướng phụ thuộc bắt buộc:

```text
presentation/infrastructure -> application -> domain
```

- `domain` không phụ thuộc Spring, JPA, HTTP, Kafka, Redis hoặc DTO presentation.
- Application định nghĩa input/output port; infrastructure triển khai output port; controller chỉ gọi input port.
- Không truy cập repository hoặc table nội bộ của bounded context khác. Giao tiếp qua public application port hoặc domain event.
- Chỉ tạo interface tại boundary cần đảo chiều dependency hoặc có nhiều implementation. Không tạo interface hình thức cho entity/value object.
- Feature frontend đặt tại `src/features/<feature>`. App chỉ chia sẻ primitive UI, auth, API client và type ổn định qua `packages/*`; không chia sẻ nguyên màn hình nghiệp vụ giữa các portal.

## 4. Java và Spring

- Dùng Java 21 và constructor injection. Không field injection.
- Khai báo biến Java bằng kiểu tường minh trong cả production code và test; không dùng `var`, kể cả enhanced for và try-with-resources. Dùng kiểu nguyên thủy (`boolean`, `int`, `long`, ...) cho giá trị phù hợp; giữ wrapper khi cần biểu diễn `null` và giữ đầy đủ generic type để dễ đọc/debug.
- Domain model ưu tiên immutable record/class và invariant tại constructor/factory. Không dùng Lombok trong domain; có thể dùng Lombok ở infrastructure/presentation để giảm boilerplate hợp lý.
- Không dùng `IllegalStateException` hoặc `RuntimeException` chung cho lỗi nghiệp vụ. Tạo domain/application exception cụ thể và ánh xạ sang error contract tại presentation.
- JPA entity chỉ nằm ở infrastructure. Dùng MapStruct cho mapping entity/domain hoặc DTO/domain; không đặt `toDomain()`/`toEntity()` thủ công trên entity.
- Transaction boundary đặt ở application service. Query dùng `@Transactional(readOnly = true)` khi phù hợp.
- Controller không chứa nghiệp vụ, không gọi JPA repository trực tiếp và không tự tạo response envelope.
- Endpoint dùng prefix cấu hình `${teachmate.api.prefix}`; không hardcode `/api/v1` trong annotation Java.
- Mọi API tenant-scoped phải lấy `TenantContext`, kiểm tra membership đang hoạt động, permission hiện hành và lọc tenant tại repository query. Không chỉ tin claims cũ trong access token.
- Authorization phải được kiểm tra cả tại HTTP boundary và application/domain boundary đối với thao tác nhạy cảm.
- Không log password, token, cookie, authorization header, API key hoặc nội dung file nhạy cảm. Structured log phải mang correlation ID; luồng tenant phải có tenant ID.
- Event liên service/module phải dùng envelope chuẩn và outbox/Kafka theo contract. Spring application event chỉ dùng cho hành vi nội bộ, đồng bộ, không đòi hỏi durability.
- Chạy formatter bằng:

```bash
cd apps/core-service
./mvnw spotless:apply
```

## 5. REST API và error model

- Contract-first: cập nhật `contracts/openapi/openapi-skeleton.yaml` trước hoặc cùng lúc với implementation.
- JSON field dùng `camelCase`; URL dùng danh từ số nhiều và `kebab-case` khi có nhiều từ.
- API response thành công dùng envelope chung `ApiResponse<T>` gồm `success`, `code`, `message`, `data` và `meta`.
- Lỗi dùng `application/problem+json`, mã lỗi ổn định dạng `UPPER_SNAKE_CASE`, thông báo tiếng Việt an toàn và correlation ID.
- Validation `422` phải có danh sách lỗi theo field, JSON Pointer, stable code và message; không trả stack trace hoặc chi tiết hạ tầng.
- Dùng đúng HTTP status: `400` request sai cú pháp/context, `401` chưa xác thực, `403` không có quyền, `404` resource không tồn tại/được che bởi tenant, `409` xung đột trạng thái, `422` validation nghiệp vụ, `429` rate limit.
- API tạo resource phải hỗ trợ idempotency khi contract yêu cầu. Pagination/filter/sort phải theo chuẩn REST của repository.
- Field mới trong response nên optional để tương thích ngược. Breaking change phải có version/migration plan và được contract compatibility test chấp nhận.
- Mỗi operation mới phải có example hợp lệ và implementation reference trong contract test suite.

## 6. Database và migration

- PostgreSQL schema thuộc bounded context; table name và column name dùng `snake_case`.
- Mọi thay đổi schema dùng Flyway migration mới. Không sửa migration đã được merge hoặc chạy trên môi trường dùng chung.
- Tên migration dùng timestamp tăng dần:

```text
VYYYYMMDDHHMM__short_description.sql
```

- Khóa chính ưu tiên UUID. Khai báo rõ foreign key, unique constraint, check constraint, index và hành vi `ON DELETE`.
- Dữ liệu thời gian dùng `TIMESTAMPTZ`; database/session timezone cấu hình `Asia/Ho_Chi_Minh`, nhưng dữ liệu trao đổi vẫn theo ISO 8601 có offset/UTC.
- Query tenant-scoped bắt buộc chứa `workspace_id`/`tenant_id`; lookup bằng ID đơn lẻ không được dùng cho resource đa tenant.
- Migration phải chạy được trên database rỗng và được kiểm chứng bằng Testcontainers/Flyway validation.

## 7. React, TypeScript và UI

- Dùng TypeScript strict; không dùng `any` nếu có thể mô hình hóa type. Không bỏ qua lỗi bằng `@ts-ignore` nếu chưa ghi rõ lý do.
- Component dùng PascalCase, hook dùng `use...`, biến/hàm dùng camelCase, constant thực sự dùng `UPPER_SNAKE_CASE`.
- Component tập trung render và interaction. API/state orchestration đặt trong feature hook/service; request chung đi qua `packages/api-client`, không gọi `fetch` rải rác trong page.
- Dùng Tailwind CSS và design tokens trong `packages/ui/src/styles.css`. Không hardcode màu/spacing lặp lại hoặc tạo CSS riêng khi utility/token đáp ứng được.
- Dùng Framer Motion có chủ đích; tôn trọng `prefers-reduced-motion`, không để animation cản thao tác hoặc làm chậm luồng chính.
- Dùng icon từ thư viện đã thống nhất; icon action phải có accessible name. Ảnh có `alt`, input có label, focus state nhìn thấy được và thao tác được bằng bàn phím.
- Form phải có label, placeholder/ví dụ rõ ràng, validation theo field, trạng thái submitting và thông báo backend bằng tiếng Việt.
- Mọi màn hình dữ liệu phải xử lý loading, empty, error, permission denied và responsive. Không hiển thị ID kỹ thuật để người dùng tự nhập nếu có thể tìm bằng email/tên hoặc chọn từ danh sách.
- Token truy cập chỉ giữ trong memory; refresh token dùng cookie `HttpOnly`. Không lưu credential trong `localStorage`/`sessionStorage`.
- Portal route phải có authentication và authorization guard. Khi đổi workspace phải refresh session/context và invalidate dữ liệu cache của workspace cũ.
- Format frontend bằng Prettier kèm Tailwind plugin:

```bash
pnpm format
```

## 8. Media, file và dữ liệu nhạy cảm

- File binary lưu ở MinIO/S3-compatible storage; database chỉ giữ metadata, ownership và object key.
- Upload phải kiểm tra kích thước, MIME type, file signature, ownership và purpose; không tin filename hoặc `Content-Type` từ client.
- Object không public mặc định. Download/preview/delete phải kiểm tra account, tenant và permission.
- Replace/delete phải dọn object cũ an toàn; nếu không có ảnh, dùng default asset của hệ thống.
- Không đưa nội dung file hoặc presigned URL dài hạn vào log/event.

## 9. Event và async processing

- Event envelope bắt buộc có event ID, event type, schema version, tenant ID, aggregate ID, occurredAt, correlation ID, causation ID và producer.
- Event type/version và payload phải khớp `contracts/asyncapi/` cùng `contracts/schemas/events/`.
- Consumer phải idempotent. Producer cần outbox khi event gắn với transaction dữ liệu.
- Chỉ thêm field optional trong cùng schema version. Breaking change tạo version mới và có kế hoạch chuyển consumer.
- Không phát event chứa password, token, dữ liệu bí mật hoặc PII không cần thiết.

## 10. Testing

- Mỗi feature phải có test cho happy path, validation, authorization, tenant isolation và business error quan trọng.
- Unit test domain/application không phụ thuộc network hoặc database. Integration test dùng Testcontainers cho PostgreSQL, Redis, Kafka hoặc hạ tầng liên quan.
- API thay đổi phải cập nhật OpenAPI examples/contract tests. Event thay đổi phải cập nhật schema validation và producer/consumer contract tests.
- Security-sensitive feature phải có regression test cho IDOR, role boundary, membership bị đình chỉ và cross-tenant access.
- Test không dùng credential trông như secret thật. Tạo dữ liệu ngẫu nhiên hoặc fixture có nhãn rõ là test.
- Không giảm assertion, disable test hoặc nới contract chỉ để CI xanh nếu hành vi nghiệp vụ chưa đúng.

## 11. Documentation

- Tài liệu thuộc đúng nhóm trong `docs/`: `product`, `architecture`, `engineering`, `quality`, `operations` hoặc `adr`.
- Cập nhật `docs/README.md` khi thêm tài liệu dài hạn. Không tạo nhiều file trùng nội dung hoặc rải tài liệu cùng chủ đề ở nhiều nơi.
- Quyết định kiến trúc khó đảo ngược cần ADR. Hướng dẫn vận hành/cấu hình phải cập nhật cùng code.
- Không ghi secret hoặc thông tin môi trường thật trong tài liệu, example, screenshot hay log.

## 12. Quality gate và Definition of Done

Trước khi mở hoặc cập nhật PR, chạy từ repository root:

```bash
make check
```

Tối thiểu phải đạt:

- Prettier, ESLint và TypeScript type-check.
- Vitest và build toàn bộ web apps.
- OpenAPI/event validation, examples và compatibility checks.
- Spotless và Maven `verify`, gồm integration/security tests.
- Docker Compose contracts cho các profile liên quan.
- Không có secret trong diff hoặc lịch sử commit.

Code chỉ hoàn tất khi acceptance criteria đạt, contract/implementation/UI/test/tài liệu đồng bộ, CI xanh, PR được review và không còn TODO ẩn trong phạm vi Story.

## 13. Quy tắc review nhanh

Reviewer phải chặn PR khi có một trong các vấn đề sau:

- Thiếu tenant/authorization check hoặc có nguy cơ IDOR.
- Secret/credential/PII xuất hiện trong code, test, log hoặc history.
- Business exception chung chung, message cho người dùng không phải tiếng Việt hoặc lỗi không theo contract.
- Controller chứa nghiệp vụ, domain phụ thuộc framework, hoặc module truy cập repository của module khác.
- Migration cũ bị sửa, migration mới không theo timestamp hoặc query đa tenant thiếu tenant key.
- UI gọi API trực tiếp rải rác, hardcode màu thay vì token, thiếu trạng thái lỗi/loading/empty hoặc không accessible.
- OpenAPI/event schema/examples không đồng bộ với implementation.
- Thiếu test cho quyền, tenant boundary hoặc luồng lỗi quan trọng.
- Required CI check chưa xanh.
