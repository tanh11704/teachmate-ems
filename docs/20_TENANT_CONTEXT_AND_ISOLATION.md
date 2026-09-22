# Tenant context and isolation

Workspace hiện là tenant boundary của ExamTwin. Mọi API dữ liệu nghiệp vụ phải xác định tenant trước
khi gọi application service; client không được đưa tenant vào payload rồi tự quyết định phạm vi dữ
liệu.

## HTTP boundary

API tenant-scoped nhận header bắt buộc:

```http
X-Tenant-Id: <workspace UUID>
Authorization: Bearer <access token>
```

`TenantContextFilter` chạy sau JWT authentication và thực hiện:

1. Parse `X-Tenant-Id` dưới dạng UUID.
2. Đối chiếu với danh sách membership đã ký trong claim `memberships`.
3. Tạo `TenantContext(tenantId, accountId, correlationId)` bất biến.
4. Đưa `tenantId` vào MDC để log có thể truy vết theo tenant.

Thiếu/sai header trả `400 TENANT_CONTEXT_REQUIRED`; tenant không thuộc access token trả
`403 CROSS_TENANT_ACCESS_DENIED`.

## Application và persistence

- Command/query tenant-scoped nhận `TenantContext`, không nhận `workspaceId` tự do từ request body.
- Application service vẫn kiểm tra membership đang hoạt động trong database để xử lý token chưa hết
  hạn nhưng membership vừa bị thu hồi.
- Port repository bắt buộc nhận `TenantContext`.
- Mọi lookup theo ID phải dùng khóa kép logic `resourceId + tenantId`. Tài nguyên tồn tại ở tenant
  khác được trả `404`, tránh tiết lộ sự tồn tại qua IDOR.
- Insert adapter từ chối entity có `workspaceId` khác tenant đang hoạt động.

## Domain events

Event phát sinh từ request dùng `DomainEventEnvelope` và sao chép `tenantId`, `correlationId` từ
`TenantContext`. Event `classroom.created` là implementation đầu tiên. Consumer phải tiếp tục dùng
`tenantId` của envelope khi ghi projection, gọi repository hoặc phát event kế tiếp; không suy diễn
tenant từ payload.

Event không được gửi trực tiếp tới Kafka trong transaction nghiệp vụ. `DomainEventPublisher` ghi
envelope vào `platform.domain_event_outbox` cùng transaction với aggregate. Kafka relay khóa batch
bằng `FOR UPDATE SKIP LOCKED`, dùng tenant ID làm partition key và chỉ chuyển trạng thái sang
`PUBLISHED` sau khi broker xác nhận. Lỗi publish được retry với exponential backoff; event vượt quá
ngưỡng thử được gửi tới dead-letter topic rồi chuyển thành `DEAD_LETTERED`.

Kafka publisher mặc định tắt để `make dev` không phụ thuộc broker. Để kiểm tra full event pipeline:

```dotenv
KAFKA_PUBLISHER_ENABLED=true
KAFKA_BOOTSTRAP_SERVERS=localhost:19092
```

Sau đó chạy `make stack` để khởi động Kafka và `make dev` để chạy ứng dụng.

## Quy tắc áp dụng cho feature mới

1. Khai báo API tenant-scoped với `X-Tenant-Id` trong OpenAPI.
2. Truyền `TenantContext` qua use case và port thay vì UUID rời.
3. Mọi repository query phải chứa tenant predicate.
4. Domain event phải dùng cùng tenant context.
5. Thêm test: header tenant giả bị `403`, object ID của tenant khác bị `404`, và event giữ đúng
   tenant ID.
