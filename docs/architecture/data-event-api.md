# Data / Event / API Specification

The runtime response envelope, protection policies, rate limiting and upload validation are defined
in [API protection controls](../engineering/api-protection-controls.md).

## Standard event envelope

Mọi domain/telemetry event phải có `eventId`, `eventType`, `schemaVersion`, `tenantId`, `aggregateId`, `occurredAt`, `receivedAt`, `correlationId`, `causationId`, producer và `payload`. Consumer deduplicate theo `eventId`, chịu được retry/out-of-order theo aggregate policy và không suy diễn event time từ thời điểm nhận.

Producer nghiệp vụ sử dụng transactional outbox trong PostgreSQL; không gọi Kafka trực tiếp trong transaction aggregate. Relay publish at-least-once, dùng `tenantId` làm partition key và chỉ đánh dấu `PUBLISHED` sau khi Kafka xác nhận. Consumer bắt buộc idempotent theo `eventId`.

Lỗi broker (timeout, mất mạng, thiếu replica, xác thực/quyền hoặc interrupt) giữ `PENDING`, tăng attempts nhưng giữ lịch gửi và dừng batch. Relay nghỉ 2s, 4s… tối đa 60s, reset sau lần gửi thành công. Lỗi do event (quá lớn, serialization, topic không hợp lệ hoặc lỗi lạ) retry theo backoff mũ trần 300s; đủ max-attempts chuyển `FAILED` để chờ DLT. DLT thành công chuyển `DEAD_LETTERED`; DLT lỗi vẫn `FAILED` và retry. Producer giới hạn max.block.ms/request.timeout.ms/delivery.timeout.ms mặc định 5000/5000/10000 ms; relay send-timeout mặc định PT12S.

Kafka header UTF-8 gồm eventId, eventType, tenantId, aggregateId và correlationId (nếu có); DLT bổ sung dltReason và attempts (số thập phân). Dòng cũ có thể thiếu correlationId. Delivery là at-least-once; consumer phải deduplicate theo eventId. Thứ tự tenant là best-effort, nhiều relay vẫn có thể đảo thứ tự.

Replay thủ công: xác định eventId, sửa nguyên nhân trước, rồi chạy trong cửa sổ vận hành phù hợp. Event có thể được gửi lại; consumer cần idempotent:

```sql
UPDATE platform.domain_event_outbox
SET status = 'PENDING', attempts = 0, next_attempt_at = now(), last_error = NULL, published_at = NULL
WHERE event_id = :event_id AND status IN ('FAILED', 'DEAD_LETTERED');
```

Quy tắc version, compatibility và schema payload được thực thi bởi `contracts/asyncapi/domain-events.yaml`, `contracts/schemas/events/` và [contract test suite](../quality/contract-test-suite.md).

## Event Catalog
- `assessment.published` (Assessment) -> assessmentId, target, policy, version; consumers: Analytics, Notification
- `attempt.started` (Attempt) -> attemptId, studentId, assessmentId, startedAt; consumers: Analytics, Audit
- `question.opened` (CBT) -> attemptId, questionId, index, timestamp; consumers: Telemetry, Feature Pipeline
- `answer.selected` (CBT) -> attemptId, questionId, option/value, elapsed; consumers: Telemetry
- `answer.changed` (CBT) -> from, to, elapsed, remainingTime; consumers: Telemetry, Behavior Features
- `question.flagged` (CBT) -> questionId, elapsed; consumers: Telemetry
- `question.revisited` (CBT) -> questionId, revisitCount; consumers: Telemetry
- `question.skipped` (CBT) -> questionId, elapsed; consumers: Telemetry
- `attempt.autosaved` (Attempt) -> attemptId, answerVersion; consumers: Audit
- `attempt.submitted` (Attempt) -> attemptId, idempotencyKey, submittedAt; consumers: Scoring, Analytics
- `attempt.scored` (Assessment) -> score, itemResults; consumers: Student Twin, Reporting
- `student.state.updated` (AI) -> studentId, conceptState, modelVersion; consumers: Adaptive, Analytics
- `irt.item.calibrated` (AI) -> questionId, a,b,c, sampleSize; consumers: Question Bank
- `adaptive.assignment.generated` (AI) -> studentId, selectedQuestions, policy; consumers: Teacher Review
- `teacher.recommendation.approved` (Teacher) -> recommendationId, modifications; consumers: Assignment
- `student.risk.detected` (Analytics) -> riskType, evidence, confidence; consumers: Teacher Notification
- `report.generated` (Reporting) -> reportId, type, scope; consumers: Notification
- `membership.created` (Organization) -> tenantId,userId,role; consumers: Audit
- `question.approved` (Question Bank) -> questionId, version, reviewerId; consumers: Audit/Search
- `model.promoted` (MLOps) -> modelName, version, stage; consumers: Audit/Inference
- `integrity.signal.detected` (Attempt) -> attemptId, signalType, evidence, severity, confidence; consumers: Teacher Review, Audit
- `integrity.review.completed` (Teacher) -> attemptId, conclusion, action, reviewerId, reason; consumers: Attempt, Reporting, Audit
- `assessment.incident.recorded` (Attempt) -> attemptId, action, reason, actorId; consumers: Audit, Analytics
- `question.feedback.submitted` (Question Bank) -> attemptId, questionId, category, comment; consumers: Teacher/Reviewer
- `attempt.regraded` (Assessment) -> attemptId, oldScore, newScore, reason, actorId; consumers: Reporting, Notification, Audit
- `intervention.created` (Analytics) -> studentId, insightIds, actions, dueDate; consumers: Assignment, Notification
- `intervention.outcome.recorded` (Analytics) -> interventionId, completion, masteryDelta, workload; consumers: Recommendation Evaluation
- `question-pack.published` (Marketplace) -> packId, version, price, currency, licenseType; consumers: Catalog/Search, Audit
- `marketplace.order.created` (Marketplace) -> orderId, buyerId, packId, priceSnapshot; consumers: Payment, Audit
- `marketplace.payment.confirmed` (Payment) -> orderId, paymentReference, paidAt; consumers: Marketplace, Audit
- `question-pack.license.granted` (Marketplace) -> licenseId, buyerScope, packId, packVersion; consumers: Question Bank, Entitlement, Audit
- `marketplace.order.refunded` (Marketplace) -> orderId, refundReference, reason; consumers: Entitlement, Notification, Audit
- `teacher.discovery-profile.published` (Teacher Discovery) -> teacherId, profileVersion, publicArea; consumers: Search/Map, Audit
- `teacher.contact-request.created` (Teacher Discovery) -> requestId, teacherId, guardianId, status; consumers: Teacher Notification, Audit

## API Groups

Quy ước REST API, response lỗi và versioning được định nghĩa trong `contracts/openapi/openapi-skeleton.yaml` và kiểm tra bởi [contract test suite](../quality/contract-test-suite.md).

- `/api/v1/auth` - Authentication, token refresh, logout
- `/api/v1/organizations` - Tenant, membership, invitation
- `/api/v1/classes` - Classroom, enrollment, groups
- `/api/v1/curriculum` - Subjects, chapters/lessons, concepts, the subject tree, concept hiding, change history and same-subject concept prerequisites (TM-43): direct links, depth-limited chain, add and remove
- `/api/v1/curriculum/platform` - Shared platform taxonomy (TM-160): published subjects and trees for teachers; draft changes, versioned releases and release history for platform publishers
- `/api/v1/questions` - Question bank, version, review, metadata
- `/api/v1/question-imports` - PDF/DOCX upload, extraction, confidence, review and commit
- `/api/v1/assessments` - Assessment authoring, publish, blueprint
- `/api/v1/attempts` - Start/resume/save/submit/scoring
- `/api/v1/telemetry` - Batch client events
- `/api/v1/integrity` - Risk signals, evidence, teacher review and resolution
- `/api/v1/incidents` - Pause/resume, extension, retake, invalidation and audit
- `/api/v1/analytics` - Student/class analytics, exam replay
- `/api/v1/interventions` - Teacher action plan and outcome tracking
- `/api/v1/ai/student-state` - BAKT inference/state
- `/api/v1/ai/irt` - Ability/item parameter operations
- `/api/v1/ai/recommendations` - Adaptive next-item/assignment
- `/api/v1/reports` - Generate/export reports
- `/api/v1/subscriptions` - Plan, usage, metering
- `/api/v1/marketplace/question-packs` - Admin authoring/publishing and teacher catalog/preview
- `/api/v1/marketplace/orders` - Checkout, order history, manual/payment-provider confirmation and refund
- `/api/v1/marketplace/licenses` - Purchased library, entitlement and source-license validation
- `/api/v1/teacher-discovery/profiles` - Public opt-in teacher search, filters, map viewport and profile detail
- `/api/v1/teacher-discovery/me` - Teacher profile, public-location controls and availability
- `/api/v1/teacher-discovery/contact-requests` - Guardian-led contact requests, teacher responses and moderation
- `/api/v1/admin` - Platform/admin/audit/model controls

## Data stores
- PostgreSQL: OLTP.
- Redis: cache/session/rate limit.
- Kafka: interaction stream.
- ClickHouse: telemetry/analytics.
- MinIO/S3: files.
- OpenSearch: optional advanced-search profile; MVP dùng PostgreSQL indexes/full-text search.

## Marketplace consistency boundaries
- PostgreSQL là source of truth cho pack version, price snapshot, order, payment record và license.
- Tạo order, xác nhận payment và cấp license là các bước idempotent; event phát qua transactional outbox.
- License chỉ được cấp sau payment `CONFIRMED`; refund/revoke không được xóa lịch sử sử dụng hoặc audit.
- Assessment đã publish giữ snapshot/version của câu hỏi, kể cả khi pack bị unlist hoặc retired.
