# Architecture Design

## Style
- Spring Boot modular monolith for core business.
- Event-driven telemetry/analytics/AI path.
- PostgreSQL OLTP + ClickHouse OLAP.
- Python/FastAPI AI service.
- Multi-tenant from authorization and schema level.
- Exam critical path chỉ phụ thuộc core service + PostgreSQL; telemetry, analytics và AI chạy bất đồng bộ và được phép degraded mà không chặn start/save/submit/score.

## Diagrams
- `../diagrams/02_high_level_architecture.png`
- `../diagrams/03_event_data_pipeline.png`
- `../diagrams/05_deployment_topology.png`

## Bounded contexts
identity, organization, classroom, curriculum, questionbank, content-import, assessment, attempt, integrity, analytics-adapter, intervention, recommendation, reporting, subscription, marketplace, teacher-discovery, payment-adapter, notification, platform-admin.

Marketplace quản lý catalog, order và license; không sở hữu nội dung câu hỏi. `questionbank` giữ question/pack version và provenance, `subscription` giữ product-plan entitlement, còn `payment-adapter` cô lập nhà cung cấp thanh toán. Giao tiếp cấp license dùng transactional outbox và idempotent consumer để tránh trả tiền thành công nhưng thiếu quyền sử dụng.

Teacher cá nhân vẫn nằm trong tenant boundary nhưng onboarding tự tạo `Personal Workspace`. UX không yêu cầu người dùng cá nhân hiểu organization/tenant trước khi tạo lớp đầu tiên.

PostgreSQL với index/full-text search là search engine mặc định của MVP. OpenSearch là optional deployment profile và chỉ được bật khi benchmark/advanced-search requirement chứng minh nhu cầu.

`teacher-discovery` là public projection có opt-in, tách khỏi dữ liệu lớp/học sinh theo tenant. Truy vấn địa lý dùng PostgreSQL/PostGIS khi triển khai; map provider nằm sau adapter cấu hình được. Public API chỉ trả về tọa độ/khu vực đã làm mờ, không trả về địa chỉ riêng tư hoặc contact data của giáo viên.

## Architecture rule
Do not split a service merely to show microservices. Split only when runtime stack, scaling profile or ownership boundary justifies it.
