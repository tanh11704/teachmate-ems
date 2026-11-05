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
Teacher teaches and assigns assessments -> Student takes CBT -> valid results/telemetry accumulate evidence -> maturity-aware analytics and BAKT + IRT when eligible -> Student Twin -> teacher insight/review -> common or personalized practice -> repeat.

Học sinh tham gia lớp mà không bắt buộc kiểm tra đầu vào. Baseline hình thành qua các bài kiểm tra thông thường; Diagnostic chỉ là công cụ giáo viên tùy chọn cho học sinh vào muộn, theo concept lớp đã dạy. Thiếu evidence dùng bài chung; chỉ cá nhân hóa trong phạm vi concept đủ bằng chứng theo policy.

## Product boundary
ExamTwin là Assessment Intelligence Platform hỗ trợ giáo viên kiểm tra, tìm điểm yếu, xem bằng chứng và quyết định can thiệp. Đây không phải LMS hoặc nền tảng dạy học trực tuyến; video lesson, live classroom, lecture/course delivery, meeting, chat dạy học và streaming nằm ngoài phạm vi.

MVP cho giáo viên tự chọn/xác nhận concept đã dạy khi tạo/chọn bài kiểm tra bổ sung; không suy nội dung đã dạy từ nội dung đã đánh giá. Module quản lý tiến độ lớp/gợi ý tự động và lịch học không phải điều kiện bắt buộc để thực hiện luồng này.

## Delivery tracks
- **Product MVP**: lớp học, curriculum có sẵn, import/ngân hàng câu hỏi, assessment, CBT, scoring, insight cơ bản và intervention. Luồng này phải hoạt động khi AI/analytics tạm thời không sẵn sàng.
- **Research Intelligence**: behavioral telemetry, BAKT, IRT, adaptive policy và đánh giá thực nghiệm. Kết quả được tích hợp bất đồng bộ và luôn có maturity/confidence/fallback.

## AI contribution
1. Behavior-Aware Knowledge Tracing (BAKT).
2. Item Response Theory (1PL/2PL).
3. Adaptive item/assignment policy với workload penalty.

## Scope tiers
### Tier A
- Authentication + RBAC + multi-tenant organization
- Classroom + enrollment
- Curriculum/concept taxonomy
- Platform-prepared curriculum; AI-assisted concept mapping + bulk teacher confirmation
- Question bank + metadata/version
- Teacher-owned question bank + source/provenance tracking
- AI-assisted PDF/DOCX question extraction + mandatory teacher verification
- Assessment + CBT exam flow
- Common benchmark exam + personalized improvement exam
- Telemetry event collection
- Kafka event pipeline
- ClickHouse behavioral analytics
- BAKT model prototype + inference
- IRT calibration/ability estimation
- Adaptive assignment engine
- Teacher analytics + Student Digital Twin
- Student/class competency radar + class heatmap
- Evidence-based learning/integrity risk signals + teacher review

### Tier B
- Exam replay
- Parent report
- Opt-in local teacher discovery with map and parent-led contact
- Subscription/metering skeleton
- Notification
- Advanced search
- Realtime live exam monitor
- Teacher intervention plan + outcome tracking
- Manual grading, regrade and student question feedback
- Exam incident controls and individual accommodations
- Admin/audit dashboard
- Content-review workflow
- Platform-admin curated question packs and marketplace catalog
- Teacher purchase/license flow with order history and entitlement

### Tier C
- Payment production-grade
- AI question generation production-grade
- Mobile application
- Advanced proctoring
- Public API ecosystem
- External LMS integrations
- Kubernetes autoscaling/HA production
- Multi-region disaster recovery
