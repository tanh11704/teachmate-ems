# Contract test suite

Bộ contract test bảo vệ các REST API và domain event khỏi thay đổi không tương thích giữa backend, frontend và các consumer.

## Chạy kiểm tra

```bash
pnpm validate:contracts
```

Kiểm tra tương thích OpenAPI với một Git ref:

```bash
pnpm test:contracts --baseline-ref origin/develop
```

CI tự động chạy contract examples trên mọi branch và kiểm tra compatibility so với commit gốc của pull request.

## REST API contracts

Các test case nằm tại `contracts/examples/openapi-contract-cases.yaml`. Mỗi case khai báo:

- `operationId` trong OpenAPI;
- request và response mẫu;
- HTTP status và media type;
- source file và symbol của implementation tương ứng.

Runner kiểm tra request/response bằng JSON Schema được khai báo trong OpenAPI, đồng thời xác nhận implementation được tham chiếu vẫn tồn tại. Các giá trị nhạy cảm trong ví dụ phải dùng placeholder như `{{VALID_PASSWORD}}` hoặc `{{ACCESS_TOKEN}}`, không ghi credential trực tiếp vào repository.

## Domain-event contracts

Các test case nằm tại `contracts/examples/domain-event-contract-cases.yaml`. Mỗi case liên kết event type với:

- domain-event envelope;
- payload schema;
- producer;
- consumer hoặc delivery adapter.

Runner kiểm tra envelope và payload bằng AsyncAPI/event schema registry. Các event được tạo trong production code phải có executable contract case; contract case cũng phải trỏ tới producer thực tế.

## Quy tắc compatibility

OpenAPI compatibility check sẽ thất bại khi phát hiện:

- xóa operation hoặc response status đã công bố;
- xóa schema hoặc property;
- biến property đang optional thành required;
- thay đổi contract nhưng không tăng `info.version`.

Ngoại lệ migration có chủ đích phải được người phụ trách duyệt và ghi rõ trong `contracts/openapi/migrations/approved.yaml`: issue, quyết định, kế hoạch chuyển đổi, fromVersion/toVersion, danh sách lỗi chính xác và dấu vân tay các cấu trúc trước/sau. Gate chỉ chấp nhận đúng tập thay đổi được duyệt khi toàn bộ điều kiện khớp; các lỗi còn lại vẫn chặn CI. Không dùng wildcard hoặc chỉ tăng version để miễn lỗi.

TM-54 được duyệt cho đúng 5 thay đổi từ 0.17.0 sang 0.18.0; kế hoạch chi tiết tại [assessment-policies.md](../engineering/assessment-policies.md). Dấu vân tay tính trên dữ liệu đã parse, sắp xếp object key đệ quy. Thay đổi schema được tham chiếu cũng phải có guard; không tự cập nhật hash nếu contract thay đổi ngoài quyết định đã duyệt.

Regression tests chạy cùng `pnpm test:web` trong CI, hoặc riêng bằng:

```bash
pnpm exec vitest run scripts/openapi-compatibility.test.mjs
```

Các fixture là phần contract lịch sử cố định, độc lập với Git HEAD và thay đổi contract tương lai. Test giữ nguyên kiểm tra cho operation/response/schema/property bị xóa và field bắt buộc ngoài phạm vi, đồng thời từ chối dùng lại migration ở phiên bản khác.

Event compatibility tiếp tục được kiểm soát bởi `scripts/validate-event-schemas.mjs` và baseline trong `contracts/schemas/events/baseline/`.

## Thêm contract case

1. Cập nhật OpenAPI hoặc event schema trước.
2. Thêm example vào file tương ứng trong `contracts/examples/`.
3. Khai báo đường dẫn implementation và symbol có thật.
4. Chạy `pnpm validate:contracts`.
5. Nếu thay đổi public REST contract, tăng `info.version` theo quy tắc versioning của dự án.
