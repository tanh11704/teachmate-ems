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

### Bảng độ phủ example

```bash
pnpm test:contracts --inventory
```

Mỗi dòng chứa HTTP method và route, `operationId`, số example và lý do miễn trừ (nếu có). Runner lấy route từ các `@RestController` của core-service và đối chiếu theo method và path. OpenAPI có thể chứa operation dự kiến chưa có route Spring. Các operation đó nằm ngoài mẫu số.

CI báo lỗi kèm method và path khi một route triển khai thiếu example hoặc lý do miễn trừ. Các khoảng trống hiện có được ghi trong `contracts/examples/openapi-example-exemptions.yaml`, theo từng method và path. Xóa miễn trừ khi bổ sung example hoặc khi xóa route. Với controller mới, dùng một path literal trong mỗi annotation mapping như các controller hiện tại để bước kiểm kê nhận diện được route.

### Response HTTP trong integration test

Các suite auth, organization, classroom, question bank và media dùng `OpenApiResponses.assertMatches` trên response trả về từ Spring Boot với PostgreSQL Testcontainers. Assertion đối chiếu method và path của request, status mong đợi, media type, header `X-Correlation-Id`, JSON Schema OpenAPI 3.1 và trường `status` của Problem Details. Với response nhị phân, assertion kiểm tra media type và body byte khác rỗng. Test nghiệp vụ kiểm tra byte mong đợi khi có fixture. Response `204` phải có body rỗng.

`./mvnw verify` từ `apps/core-service` chạy các assertion trong bước Backend quality của CI. Thông báo schema chỉ in vị trí và từ khóa vi phạm để bảo vệ dữ liệu trong response.

**Mục tiêu độ phủ.** Mọi route REST đã triển khai cần ít nhất một `OpenApiResponses.assertMatches` trên response HTTP thật của ca thành công. Khuyến khích thêm assertion cho các nhánh lỗi đã khai báo trong OpenAPI, ưu tiên validation, phân quyền và truy cập chéo tenant.

**Quy tắc cho route mới.** Kể từ khi merge TM-174, PR tạo operation mới hoặc controller mới ở bất kỳ module nào phải kèm assertion runtime trên response ca thành công cho từng route mới ngay trong PR đó. Reviewer kiểm tra yêu cầu này trong quá trình review PR.

**Mở rộng các route hiện có.** Tại thời điểm bàn giao TM-174, 93 trong 231 route REST đã triển khai có assertion cho ca thành công trong auth, organization, classroom, question bank và media. Mở rộng dần theo module, ưu tiên các module có thao tác ghi dữ liệu nghiệp vụ hoặc chấm điểm, như assignment/assessment và notification, rồi đến các module chỉ đọc.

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
