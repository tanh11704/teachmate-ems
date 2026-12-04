# Truy vết audit xuyên hệ thống (TM-112)

System Admin tra cứu thay đổi quản trị và trạng thái gửi event của cùng một thao tác
để điều tra sự cố. Timeline ghép bản ghi từ `platform.audit_trail` và outbox.
Phạm vi AC1 đã thu hẹp: consumer receipt và phiên bản model chưa được truy vết,
cần PO đồng ý với giới hạn này.

## Dữ liệu và nguồn ghi

Migration `V202612040001__create_audit_trail.sql` tạo bảng `platform.audit_trail`.
Trigger chặn UPDATE và DELETE từng dòng. Bảng giữ ID actor và tenant nhưng không
đặt khóa ngoại để giữ lịch sử theo hướng của [ADR-008](../adr/0008-account-anonymization-strategy.md).
Cột JSONB `changes` chứa `previous` và `next`, giới hạn 16 KB mỗi bản ghi.
Thời điểm ghi dùng UTC với độ chính xác micro giây.

Recorder ghi trail trong transaction của thao tác gốc. Lỗi ghi trail làm rollback
thao tác cùng những thay đổi và audit riêng trong transaction đó.

| Nguồn | Action | Target |
| --- | --- | --- |
| `PLATFORM_ADMIN` | `ACCOUNT_LOCKED`, `ACCOUNT_UNLOCKED`, `TENANT_LOCKED`, `TENANT_UNLOCKED` | `ACCOUNT` hoặc `WORKSPACE`, ID UUID |
| `ACCESS_CONTROL` | `ROLE_CREATED`, `ROLE_UPDATED`, `ROLE_PERMISSIONS_REPLACED`, `ACCOUNT_OVERRIDES_REPLACED` | `ROLE` theo mã role hoặc `ACCOUNT` theo UUID |
| `MEMBERSHIP` | `ROLE_CHANGED`, `SUSPENDED`, `REACTIVATED` | `MEMBERSHIP`, ID UUID |
| `PLAN` | `PLAN_CREATED`, `PLAN_VERSION_SCHEDULED`, `DEFAULT_PLAN_CHANGED` | `PLAN`, ID UUID |
| `SUBSCRIPTION` | `TRIAL_STARTED`, `ACTIVATED`, `RENEWED`, `PAUSED`, `RESUMED`, `CANCELLED`, `EXPIRED`, `PAYMENT_RECORDED`, `INVOICE_VOIDED` | `SUBSCRIPTION`, ID UUID |
| `ACTIVE_STUDENT` | `ACTIVE_STUDENT_SNAPSHOT_REVISED` | `ACTIVE_STUDENT_SNAPSHOT`, khóa `workspaceId:YYYY-MM` |
| `FEATURE_FLAG` | `FLAG_CREATED`, `RULE_SET`, `RULE_CLEARED` | `FEATURE_FLAG`, ID UUID |
| `MODERATION` | `CASE_WARN`, `CASE_HIDE_AVATAR`, `CASE_LOCK`, `CASE_DISMISS`, `APPEAL_UPHELD`, `APPEAL_OVERTURNED` | `MODERATION_CASE`, ID UUID |

Đối soát active-student lần đầu có `previous=null`. Job chốt kỳ tự động chỉ đặt
correlation, không ghi trail. Hết hạn subscription do job vẫn có trail.

## Correlation ID

- Server luôn sinh ID cho request. Header hợp lệ của client chỉ góp tối đa 91 ký
  tự đầu làm tiền tố, nối thành `<ref>.<uuid>`. Header thiếu hoặc sai dùng UUID
  thuần. Lấy ID đầy đủ từ response header `X-Correlation-ID` cho lần tra cứu sau.
- Job dùng `job-<tên>-<uuid>`. Recorder dùng `sys-<uuid>` khi MDC không có ID hợp lệ.
- Tra `correlationId` bằng khớp chính xác toàn bộ giá trị, không khớp tiền tố.
  Event cũ thiếu correlation vẫn tra được theo aggregate hoặc tenant.

## API cho admin-web

Cả hai endpoint yêu cầu claim `SYSTEM_MANAGE` và kiểm tra quyền hiện hành của
System Admin trong workspace PLATFORM (D24). Token còn hạn không khôi phục quyền
đã bị thu hồi.

| Method | Path sau `/api/v1/admin` | Kết quả |
| --- | --- | --- |
| GET | `/audit-trail` | `ApiResponse` với `items`, `nextCursor`, `hasMore` trong `data` |
| GET | `/audit-trail/export` | Tệp CSV UTF-8, `Cache-Control: no-store` |

- Dùng ít nhất một trong `correlationId`, `targetId`, `tenantId`. Có thể thêm
  `actorId`, `from`, `to`. Bộ lọc kết hợp AND. Khoảng thời gian gồm `from` và
  loại `to`, mặc định 7 ngày đến hiện tại, tối đa 90 ngày.
- Timeline mặc định 50 dòng, giới hạn 1–100. Hai nguồn sắp xếp giảm dần theo thời
  điểm rồi UUID. Gửi lại cursor nguyên vẹn với cùng bộ lọc để lấy trang tiếp.
  Event chỉ có metadata giao nhận. Khi lọc theo actor hoặc target không phải UUID,
  timeline chỉ đọc bản ghi thao tác.
- Export áp dụng cùng bộ lọc và thứ tự. Giới hạn 10.000 dòng; vượt ngưỡng trả
  `422 AUDIT_EXPORT_TOO_LARGE` để người dùng thu hẹp điều kiện. Tên file UTC theo
  mẫu `audit-trail-yyyyMMddTHHmmssZ.csv`. Lỗi dùng `application/problem+json`,
  kể cả khi client yêu cầu CSV.

Dòng header CSV luôn có thứ tự sau:

```text
occurredAt,kind,source,action,actorId,tenantId,targetType,targetId,correlationId,deliveryStatus
```

Hàng EVENT dùng event type ở cột `action` và aggregate ID ở `targetId`. CSV
bỏ email, lý do, snapshot trước/sau, payload và lỗi gửi outbox. Ô bắt đầu bằng
`=`, `+`, `-`, `@`, tab hoặc carriage return được thêm dấu nháy đơn để tránh
thực thi công thức. CSV dùng CRLF và đặt dấu nháy kép quanh ô có dấu phẩy, dấu
nháy kép hoặc ký tự xuống dòng.

Xem response, headers và examples trong [OpenAPI](../../contracts/openapi/openapi-skeleton.yaml).

## Chỉ mục và vận hành

- Audit trail dùng ba index `audit_trail_correlation_idx`, `audit_trail_target_idx`
  và `audit_trail_tenant_idx` cho khóa lọc chính và thứ tự trang. Không giữ index
  chỉ theo thời gian hoặc actor vì truy vấn phải có ít nhất một khóa chính,
  còn thời gian và actor là điều kiện lọc thêm.
- Outbox dùng `domain_event_outbox_correlation_idx` và
  `domain_event_outbox_aggregate_idx` cho correlation và aggregate.
  `domain_event_outbox_tenant_time_idx` phục vụ truy vấn theo tenant và sắp
  xếp theo `created_at DESC, event_id DESC`.

### Rủi ro cần theo dõi

- Khi vi phạm constraint, log Hibernate có thể chứa `Failing row contains` với
  cả `reason` và `changes` (review L1b N1). Cần xử lý riêng việc che dữ liệu
  chi tiết của lỗi SQL trong log.
- Bộ chặn key bí mật chỉ duyệt Map/List (review L3 N2). Dùng snapshot nguồn
  gồm Map/List và giá trị thuần để bộ chặn kiểm tra được các key lồng nhau.
  Không dựa vào bộ chặn để lọc trường bên trong object hoặc record được Jackson
  serialize sau đó.
- Export có thể nạp tối đa 10.001 dòng từ mỗi nguồn trước khi kiểm giới hạn
  tổng, tức khoảng 20.000 dòng trong bộ nhớ, kể cả snapshot JSONB. Thu hẹp
  bộ lọc khi export lớn. Nếu cần tối ưu, có thể dùng projection riêng bỏ
  `changes` trên đường export.
- D24 được kiểm ở HTTP và khi vào use case, nên request hợp lệ có hai lượt
  kiểm tra quyền. Timeline có trang chứa thao tác còn kiểm quyền khi gọi
  `accountEmails` để tra email theo lô. Chấp nhận chi phí này để từng điểm đọc
  vẫn áp dụng quyền hiện hành.
