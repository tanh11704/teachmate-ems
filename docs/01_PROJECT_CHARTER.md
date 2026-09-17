# ExamTwin - Project Charter

## Tên đề tài
Xây dựng nền tảng đánh giá và học tập thích ứng trên máy tính sử dụng mô hình theo dõi tri thức dựa trên hành vi và lý thuyết đáp ứng câu hỏi (ExamTwin Intelligence Platform)

## Vision
ExamTwin là nền tảng Assessment & Learning Intelligence teacher-first B2B2C. Giáo viên/trung tâm trả phí; học sinh thuộc lớp sử dụng miễn phí theo entitlement của tenant.

## Core problem
- Điểm số không giải thích được nguyên nhân sai/chậm/không ổn định.
- Một giáo viên khó cá nhân hóa assessment cho hàng chục/hàng trăm học sinh.
- Học sinh bị tăng workload bằng nhiều đề thay vì chọn đúng câu cần làm.

## Core loop
Teacher creates assessment -> Student takes CBT -> telemetry -> BAKT + IRT -> Student Twin -> teacher insight -> adaptive assignment -> repeat.

## AI contribution
1. Behavior-Aware Knowledge Tracing (BAKT).
2. Item Response Theory (1PL/2PL).
3. Adaptive item/assignment policy với workload penalty.

## Scope tiers
### Tier A
- Authentication + RBAC + multi-tenant organization
- Classroom + enrollment
- Curriculum/concept taxonomy
- Question bank + metadata/version
- Assessment + CBT exam flow
- Telemetry event collection
- Kafka event pipeline
- ClickHouse behavioral analytics
- BAKT model prototype + inference
- IRT calibration/ability estimation
- Adaptive assignment engine
- Teacher analytics + Student Digital Twin

### Tier B
- Exam replay
- Question import DOCX/PDF ở mức hỗ trợ
- Parent report
- Subscription/metering skeleton
- Notification
- Advanced search
- Realtime live exam monitor
- Admin/audit dashboard
- Content-review workflow

### Tier C
- Marketplace
- Payment production-grade
- AI question generation production-grade
- Mobile application
- Advanced proctoring
- Public API ecosystem
- External LMS integrations
- Kubernetes autoscaling/HA production
- Multi-region disaster recovery
