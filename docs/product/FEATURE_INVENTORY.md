# TeachMate EMS - Feature Inventory

Tài liệu này tổng hợp phạm vi từ Project Charter, SRS, Architecture, AI Research Plan, Data/Event/API Specification, Business Plan, Test/Security Plan, DevOps/MLOps, Roadmap, Demo Plan và các ADR.

## Product boundary và delivery tracks

- ExamTwin là Assessment Intelligence Platform, không phải LMS/online teaching platform.
- Ngoài phạm vi: video lesson, live classroom, course/lecture delivery, meeting, teaching chat và streaming.
- `product-mvp`: lớp → import/tạo câu hỏi → assessment → CBT → scoring → teacher insight → intervention → re-assessment.
- `research-intelligence`: telemetry → BAKT/IRT → adaptive policy và thực nghiệm. Track này không được chặn critical path của kỳ thi.

## Actors

1. Student: tham gia lớp, làm CBT/assignment, xem phản hồi và nhận bài luyện thích ứng.
2. Teacher: quản lý lớp, nội dung, assessment, analytics và duyệt khuyến nghị AI.
3. Parent: xem tiến độ của học sinh khi có liên kết và quyền truy cập hợp lệ.
4. Organization Manager: quản lý tenant, giáo viên, lớp, quota và báo cáo tổ chức.
5. Content Reviewer: kiểm duyệt nội dung, metadata, psychometric và lifecycle câu hỏi.
6. System Admin: quản trị platform, model, audit, feature flag và vận hành.
7. Content Admin: biên soạn, kiểm duyệt, định giá và phát hành bộ câu hỏi platform-owned.

## P0 - Nền tảng và phạm vi lõi

### Platform foundation

- Monorepo, local environment và developer onboarding.
- CI trên mọi branch; CD publish container trên `main`.
- OpenAPI, event contract và schema validation/versioning.
- PostgreSQL/Flyway, Redis, Kafka, ClickHouse và MinIO/S3 boundaries; OpenSearch là optional profile sau khi PostgreSQL search không còn đáp ứng.
- Correlation ID, structured log, metrics, trace và health endpoint.
- Error model, validation, pagination, idempotency và API versioning conventions.
- Seed/demo data, backup demo và environment configuration.

### IAM, tenant và organization

- Đăng ký, đăng nhập, logout, access token và refresh token.
- Tự tạo Personal Workspace sau khi giáo viên cá nhân xác minh email hoặc đăng nhập Google hợp lệ; organization/tenant được ẩn khỏi onboarding cơ bản.
- RBAC: System Admin, Org Owner/Manager, Teacher, Reviewer, Student và Parent.
- Tenant context và tenant isolation cho mọi dữ liệu nghiệp vụ.
- Tạo/cập nhật tenant và organization profile.
- Invitation bằng link/code; membership lifecycle.
- Quản lý role và quyền thành viên.
- Liên kết phụ huynh-học sinh và kiểm tra quyền truy cập.
- Audit hành động nhạy cảm.

### Classroom và enrollment

- Tạo, cập nhật, lưu trữ và nhân bản lớp.
- Join lớp bằng code/invitation, lưu thời điểm enrollment; không bắt buộc Diagnostic khi tham gia lớp mới hoặc lớp đang học.
- Tách enrollment, student maturity, nội dung lớp đã dạy và điều kiện kiểm tra bổ sung; join không tự giao lại toàn bộ đề lịch sử.
- Import danh sách học sinh.
- Enrollment history theo academic year.
- Nhóm học sinh thủ công hoặc do AI đề xuất.
- Teacher assistant/co-teacher và quyền theo lớp.

### Curriculum và knowledge graph

- Program, Subject, Topic, Concept/Skill CRUD.
- Cây curriculum và thứ tự hiển thị.
- Prerequisite graph giữa concept.
- Mapping câu hỏi tới một hoặc nhiều concept.
- Version curriculum và bảo toàn dữ liệu lịch sử.
- Platform chuẩn bị sẵn taxonomy; AI đề xuất concept mapping, bulk-confirm high-confidence và queue phần unresolved.

### Question bank

- Câu hỏi multiple choice, true/false và short answer; boundary mở rộng loại câu hỏi.
- Question editor, preview và validation.
- Metadata do giáo viên khai báo: expected time, cognitive level, source, author và concept.
- Độ khó thực nghiệm được dẫn xuất từ kết quả FINALIZED hợp lệ; trước 30 mẫu hiển thị "Chưa đủ dữ liệu".
- Versioning; teacher-private dùng Draft → Ready → Archived, còn platform/marketplace dùng lifecycle review/calibration đầy đủ.
- Content review: submit, approve, reject và comment.
- Psychometric parameters và raw item statistics; nhãn difficulty được dẫn xuất từ policy có phiên bản.
- Search/filter theo subject, concept, difficulty, status, quality và exposure.
- Usage/exposure tracking.
- Ownership/visibility: teacher-private, organization-shared, platform-owned và licensed; giữ provenance tới tài liệu, đề, batch, trang và version nguồn.
- Import DOCX/PDF bằng AI/OCR, confidence theo field, trạng thái unresolved, duplicate detection và human review bắt buộc.
- Ngân hàng tách rõ câu hỏi tự tạo, được organization chia sẻ và đã mua license.

### Assessment authoring và assignment

- Homework, quiz, diagnostic, mock exam, timed drill và adaptive practice.
- Assessment editor và versioning.
- Blueprint theo concept và distribution độ khó.
- Manual item selection và item ordering.
- Policy: timer, attempts, reconnect, feedback, shuffle và availability window.
- Preview/validate/publish assessment.
- Giao cho lớp, nhóm hoặc cá nhân.
- Publish event và notification.
- Common benchmark cho toàn lớp hoặc personalized improvement theo weakness/mastery từng học sinh.
- Repetition policy: unseen-only, previously-incorrect, allow-repeat, mixed ratio, minimum reuse interval và exposure limit.
- Optional late-join Diagnostic & Baseline Assessment: giáo viên tùy chọn kiểm tra bổ sung cho học sinh vào muộn, chỉ theo concept lớp đã dạy để xác định nhu cầu ôn tập và khả năng theo kịp. Có thể bỏ qua nếu học sinh đã học ở nơi khác.
- MVP: giáo viên tự chọn/xác nhận concept đã dạy ngay khi tạo/chọn Diagnostic; lưu phạm vi, người xác nhận và thời điểm. Không coi concept đã được kiểm tra là đã được dạy.
- Không có nội dung đã dạy, thiếu câu hỏi hoặc bỏ qua Diagnostic: vẫn cho join và nhận bài chung, không tạo đề rỗng. Chỉ hiển thị/mở assignment được giao hợp lệ theo enrollment, target và availability.
- Common Benchmark/assessment chung là lựa chọn khi thiếu evidence; không tự yêu cầu Diagnostic. Personalized Improvement chỉ dùng phạm vi concept có bằng chứng đạt policy.

### CBT và attempt

- Danh sách bài được giao và eligibility.
- Start attempt an toàn; attempt snapshot bất biến.
- Question rendering và answer input theo từng loại câu hỏi.
- Timer, question navigator, flag và review.
- Autosave có version và chống ghi đè.
- Reconnect/resume theo policy.
- Offline/local persistence ở mức phù hợp.
- Idempotent submit.
- Auto scoring; raw answer và normalized answer.
- Tier A short answer chỉ exact/normalized auto-grade; essay/chấm chủ quan thuộc manual grading Tier B.
- Result/feedback theo assessment policy.
- Live monitor trạng thái session cơ bản.
- Integrity signals: tab blur, fullscreen exit, copy/paste, concurrent session, device/IP change, abnormal speed và suspicious similarity.
- Teacher review integrity evidence/confidence và kết luận Explained/Suspicious/Confirmed; không tự động kết luận gian lận.
- Incident handling: pause/resume, thêm thời gian, reconnect/retake, invalidate có lý do/audit.
- Accommodation theo học sinh; phản hồi câu hỏi/sự cố từ học sinh.
- Manual grading, score override, sửa đáp án và bulk regrade có audit/notification.
- Accessibility: keyboard, semantic HTML và contrast.

### Telemetry và event pipeline

- Client event collector và batch ingestion.
- Events: question opened, answer selected/changed, flagged, revisited và skipped.
- Attempt started/autosaved/submitted/scored events.
- Kafka producer/consumer và schema version.
- Transactional outbox và retry/dead-letter strategy.
- Deduplicate/out-of-order handling.
- ClickHouse telemetry storage và retention.
- Feature pipeline phục vụ analytics/AI.
- Event lag và ingestion dashboard.

### Analytics và Student Twin

- Longitudinal student profile.
- Maturity NEW / INSUFFICIENT_DATA / EMERGING / ESTABLISHED cập nhật theo evidence và policy; NEW không đồng nghĩa phải làm Diagnostic.
- Baseline tích lũy từ quiz, homework, mock exam, benchmark và Diagnostic tùy chọn khi kết quả hợp lệ/đạt quality gate; không cần Diagnostic để chuyển maturity.
- Maturity có thể khác nhau theo concept, kèm source, sample size, chất lượng, as-of và policy version. Thiếu evidence không có nghĩa là yếu; một bài ngắn điểm thấp không đủ kết luận yếu lâu dài.
- Mastery theo concept và trajectory.
- Ability và behavioral indicators.
- CBT readiness: knowledge, pace, stability và review efficiency.
- Evidence/confidence cho insight.
- Class heatmap, weakness/risk filter và drill-down.
- Risk detection và teacher alert.
- Exam Replay từ interaction timeline.
- Teacher dashboard và student progress dashboard.
- Radar tách concept mastery và CBT readiness; có student view, class aggregate, sample size/uncertainty và evidence drill-down.
- Learning/process anomaly: pace bất thường, answer instability, ineffective review, guessing pattern và prerequisite gap.
- Cohort comparison có privacy guard; so lớp/nhóm/giai đoạn và học sinh với chính mình.
- Intervention plan, deadline, hành động và before/after outcome.

### BAKT và research pipeline

- EdNet ingestion/snapshot và synthetic dataset generator.
- Privacy-safe Vietnamese pilot dataset khi đủ consent.
- Feature engineering: correctness, difficulty, elapsed time, answer changes, revisit/skip và exam state.
- Baseline BKT, DKT, SAKT/attention và correctness-only encoder.
- BAKT model: embeddings, fusion, encoder và prediction/mastery/behavior heads.
- Training, evaluation và calibration metrics: AUC, Accuracy, F1, NLL, Brier và ECE.
- Ablation study cho behavioral features.
- Model serving/student-state inference.
- Model version và feature version trong output/audit.
- Rule-based fallback khi AI không sẵn sàng.

### IRT

- Cold-start bằng teacher/prior difficulty và simple statistics; chỉ dùng 1PL/2PL khi đạt sample/quality gate.
- IRT 1PL/2PL item calibration.
- Student ability estimation.
- Minimum sample/quality gate trước calibration.
- Parameter stability evaluation.
- Lưu difficulty/discrimination/sample size vào question bank.
- IRT API và scheduled/offline calibration job.

### Adaptive recommendation

- Next-item policy theo information, weakness và coverage.
- Exposure và workload penalty.
- Adaptive assignment generation cho cá nhân/nhóm chỉ trên concept đủ evidence theo policy; kiểm tra từng học sinh/concept trong nhóm, giải thích phần chưa đủ và cho phép dùng đề chung.
- Rule-based fallback ghi provenance, không được gắn nhãn cá nhân hóa đáng tin cậy khi thiếu evidence; mọi draft cần teacher review trước publish/assign.
- Evidence, confidence và policy version.
- Teacher review: accept, modify hoặc reject.
- Tạo assignment từ recommendation đã duyệt.
- Đánh giá questions-to-confidence và workload reduction.
- Theo dõi teacher acceptance/modification, completion, mastery delta và radar balance để đánh giá hiệu quả khuyến nghị.

## P1 - Sản phẩm mở rộng

### Tìm giáo viên dạy thêm gần học sinh

- Giáo viên opt-in hồ sơ công khai, chọn môn/khối/hình thức, khu vực và địa điểm nhận học sinh.
- Phụ huynh/học sinh tìm theo khu vực/bán kính, môn và khối; xem kết quả dạng danh sách hoặc map với marker vị trí đã làm mờ.
- Trang chi tiết có thông tin giới thiệu, lịch nhận học sinh và học phí tham khảo nếu giáo viên muốn công khai.
- Phụ huynh/người giám hộ gửi yêu cầu liên hệ; giáo viên quản lý yêu cầu, tạm ẩn hồ sơ hoặc ngừng nhận học sinh.
- Kiểm duyệt, báo cáo, chống spam và bảo vệ địa chỉ/liên hệ; không dùng dữ liệu lớp riêng tư để xếp hạng công khai.

### Curated question marketplace

- Content Admin tạo bộ câu hỏi từ câu hỏi platform-owned và khai báo distribution rights/provenance.
- Review, version và lifecycle Draft → Review → Published → Unlisted/Retired.
- Catalog có search/filter, metadata, curriculum coverage, giá và preview giới hạn không lộ đáp án.
- Giáo viên mua cho cá nhân hoặc organization; order giữ price/currency/license snapshot.
- Payment abstraction hỗ trợ admin-confirmed payment ở MVP và cổng thanh toán/webhook ở giai đoạn production.
- Purchase thành công cấp license/entitlement, đưa pack vào thư viện đã mua và cho phép dùng khi tạo assessment.
- License không chuyển ownership; giới hạn clone/edit/export/reshare và luôn giữ source pack/version.
- Order history, refund/revoke policy, reconciliation và audit đầy đủ.

### Reporting, parent và notification

- Báo cáo cá nhân, lớp và organization.
- PDF/CSV export.
- Parent-child authorization và parent dashboard.
- Weekly progress, assessment result, feedback và schedule.
- Notification in-app/email cho assignment, result, risk và report.
- Notification preference, delivery status và retry.

### Subscription và entitlement

- Plan Teacher/Center/Enterprise.
- Feature entitlement và quota.
- Active-student metering theo tenant/billing cycle.
- Student sử dụng entitlement từ teacher/organization, không có paywall cá nhân.
- Usage/quota dashboard và cảnh báo giới hạn.
- Subscription skeleton, không bao gồm payment production-grade ở P1.

### Admin và operations

- Tenant/user administration.
- Feature flag management.
- Abuse moderation.
- Audit explorer từ user action tới event/model output.
- Model registry/version/deployment status.
- Service health, event lag, API latency và error-rate dashboard.
- Data retention, deletion/export request và research pseudonymization.

## P2 - Hậu kỳ / tùy chọn

- Payment production-grade.
- AI question generation production-grade với human review.
- Mobile application.
- Advanced proctoring.
- Public API ecosystem và developer portal.
- External LMS integrations.
- Kubernetes autoscaling/HA.
- Multi-region disaster recovery.

## Cross-cutting quality

- Unit tests: JUnit/Mockito, pytest và Vitest.
- Integration tests bằng Testcontainers.
- Contract tests cho OpenAPI và event schema.
- Playwright E2E cho các user journey quan trọng.
- k6 scenarios: concurrent CBT, telemetry batching, submit spike, AI throughput và analytics latency.
- Tenant isolation/IDOR, RBAC, rate limit, input/file validation và audit tests.
- Marketplace authorization, preview redaction, idempotent payment/license, content-right và order-state tests.
- p95 API nghiệp vụ thường dưới 300 ms theo benchmark được định nghĩa.
- Autosave reliability, submit idempotency và eventual consistency cho analytics.
- TLS, password hashing, privacy-by-design và data minimization.
- Dataset/model reproducibility qua MLflow.
- Local Docker Compose; staging/production container delivery.
- Demo seed data, recorded backup và research result freeze.
