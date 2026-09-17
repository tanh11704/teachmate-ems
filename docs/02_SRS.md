# Software Requirements Specification (SRS)

## Actors
- **Student / Học sinh**: Tham gia lớp, thực hiện CBT/assignment, xem phản hồi, nhận bài luyện thích ứng.
- **Teacher / Giáo viên**: Tạo lớp, quản lý học sinh, ngân hàng câu hỏi, assessment, theo dõi lớp, duyệt khuyến nghị AI.
- **Parent / Phụ huynh**: Xem báo cáo tiến độ khi được giáo viên/tổ chức cho phép.
- **Org Manager / Quản lý trung tâm/trường**: Quản lý tenant, giáo viên, lớp, quota, báo cáo tổ chức.
- **Content Reviewer / Kiểm duyệt nội dung**: Duyệt câu hỏi, metadata, chất lượng psychometric, lifecycle item.
- **System Admin / Quản trị hệ thống**: Quản trị platform, model, audit, feature flags, vận hành.

## Functional Requirements

### IAM & Multi-tenancy
- **FR-IAM-01** - Hệ thống cho phép đăng ký/đăng nhập và quản lý access/refresh token.
- **FR-IAM-02** - Hỗ trợ RBAC với System Admin, Org Owner/Manager, Teacher, Reviewer, Student, Parent.
- **FR-IAM-03** - Mọi dữ liệu nghiệp vụ phải gắn tenant và được kiểm tra tenant isolation.
- **FR-IAM-04** - Cho phép mời thành viên bằng link/code và quản lý trạng thái membership.
- **FR-IAM-05** - Ghi audit log cho hành động nhạy cảm: role, question approval, assessment publish, model deploy.

### Classroom
- **FR-CLS-01** - Giáo viên tạo, cập nhật, lưu trữ và nhân bản lớp.
- **FR-CLS-02** - Thêm học sinh bằng code, invitation hoặc import danh sách.
- **FR-CLS-03** - Tạo nhóm học sinh thủ công hoặc từ đề xuất AI.
- **FR-CLS-04** - Theo dõi lịch sử lớp theo academic year và enrollment.
- **FR-CLS-05** - Cho phép teacher assistant/đồng giáo viên theo quyền được cấp.

### Curriculum & Knowledge Graph
- **FR-CUR-01** - Quản lý Program > Subject > Topic > Concept/Skill.
- **FR-CUR-02** - Khai báo prerequisite giữa các concept.
- **FR-CUR-03** - Mapping câu hỏi tới một hoặc nhiều concept.
- **FR-CUR-04** - Version curriculum để không phá dữ liệu cũ.

### Question Bank
- **FR-QB-01** - Tạo câu hỏi multiple choice, true/false, short answer; kiến trúc mở cho loại khác.
- **FR-QB-02** - Hỗ trợ versioning và lifecycle Draft > Review > Approved > Pilot > Calibrated > Production > Retired.
- **FR-QB-03** - Lưu metadata: difficulty, expected time, cognitive level, source, author, concept.
- **FR-QB-04** - Lưu psychometric parameters và item statistics sau khi đủ dữ liệu.
- **FR-QB-05** - Tìm kiếm/lọc theo subject, concept, difficulty, status, quality, exposure.
- **FR-QB-06** - Import question source và có bước human review trước production.
- **FR-QB-07** - Theo dõi usage/exposure để giảm lặp câu.

### Assessment & CBT
- **FR-AS-01** - Tạo homework, quiz, diagnostic, mock exam, timed drill và adaptive practice.
- **FR-AS-02** - Tạo đề theo blueprint về concept và distribution độ khó.
- **FR-AS-03** - Publish assessment tới lớp/nhóm/cá nhân.
- **FR-CBT-01** - CBT client có timer, question navigator, flag, review, autosave.
- **FR-CBT-02** - Hỗ trợ reconnect/resume trong giới hạn policy.
- **FR-CBT-03** - Submit sử dụng idempotency để ngăn xử lý trùng.
- **FR-CBT-04** - Chấm tự động các dạng hỗ trợ và lưu raw answer + normalized answer.
- **FR-CBT-05** - Ghi behavioral telemetry như open, select, change, skip, revisit, flag, submit.
- **FR-CBT-06** - Cho phép live monitor trạng thái session ở mức cơ bản.

### Analytics & Student Twin
- **FR-AN-01** - Tạo longitudinal profile cho từng học sinh.
- **FR-AN-02** - Hiển thị mastery theo concept, ability, behavior indicators và trajectory.
- **FR-AN-03** - Class heatmap cho phép lọc học sinh theo weakness/risk.
- **FR-AN-04** - Exam Replay tái dựng timeline từ telemetry.
- **FR-AN-05** - Tạo CBT Readiness profile theo knowledge, pace, stability, review efficiency.
- **FR-AN-06** - Analytics phải trace được bằng evidence thay vì chỉ có kết luận AI.

### AI Intelligence
- **FR-AI-01** - BAKT dự đoán xác suất trả lời đúng tiếp theo từ chuỗi interaction.
- **FR-AI-02** - BAKT xuất representation/mastery proxy theo concept phục vụ downstream.
- **FR-AI-03** - IRT 1PL/2PL ước lượng student ability và item difficulty/discrimination.
- **FR-AI-04** - Adaptive engine chọn câu dựa trên information, weakness, curriculum coverage, exposure và workload.
- **FR-AI-05** - Teacher luôn có quyền accept/modify/reject khuyến nghị.
- **FR-AI-06** - Model inference phải gắn model version và feature version để audit.
- **FR-AI-07** - Có baseline và experiment tracking để chứng minh model custom vượt/khác baseline.
- **FR-AI-08** - Có cơ chế fallback rule-based khi AI service không sẵn sàng.

### Reporting & Business
- **FR-REP-01** - Sinh báo cáo cá nhân và báo cáo lớp.
- **FR-REP-02** - Cho phép export PDF/CSV ở mức triển khai phù hợp.
- **FR-BIZ-01** - Meter active students theo tenant và chu kỳ billing.
- **FR-BIZ-02** - Học sinh trong lớp được sử dụng feature theo plan của giáo viên/tổ chức, không cần tự thanh toán.
- **FR-BIZ-03** - Plan/quota có thể cấu hình theo teacher/center/enterprise.

### Admin & Operations
- **FR-ADM-01** - Quản trị tenant, user, feature flag và abuse moderation.
- **FR-ADM-02** - Theo dõi model versions và trạng thái deployment.
- **FR-ADM-03** - Theo dõi service health, event lag, API latency và error rate.
- **FR-ADM-04** - Cho phép truy vết audit từ user action tới business event/model output.

## Non-functional Requirements
- **NFR-01 (Scalability)**: Thiết kế cho horizontal scaling của API, AI inference và consumer; không hard-code quy mô một lớp.
- **NFR-02 (Performance)**: Mục tiêu ban đầu: p95 API nghiệp vụ thường < 300 ms trong benchmark đã định nghĩa; AI inference có SLA riêng.
- **NFR-03 (Reliability)**: Không mất câu trả lời đã autosave khi client reconnect; submit phải idempotent.
- **NFR-04 (Consistency)**: Transactional data dùng PostgreSQL; analytics eventual consistency chấp nhận được.
- **NFR-05 (Security)**: TLS, hashed password, RBAC, tenant isolation, rate limit, validation, audit.
- **NFR-06 (Privacy)**: Data minimization, consent/notice phù hợp, retention policy, pseudonymization cho nghiên cứu.
- **NFR-07 (Observability)**: Distributed tracing, metrics, logs và correlation ID cho request/event.
- **NFR-08 (Maintainability)**: Modular monolith theo bounded context; contract rõ cho event/service.
- **NFR-09 (Extensibility)**: Assessment types, question types, curriculum và model có version/plugin boundary.
- **NFR-10 (Portability)**: Chạy local bằng Docker Compose; có manifest để mở rộng lên k3s/Kubernetes.
- **NFR-11 (Accessibility)**: Keyboard navigation cơ bản, contrast phù hợp, semantic HTML cho CBT.
- **NFR-12 (Explainability)**: AI recommendation phải có evidence fields và confidence; tránh black-box statement không nguồn.
- **NFR-13 (MLOps Reproducibility)**: Dataset snapshot, code version, hyperparameters và artifact phải trace được.
- **NFR-14 (Data Quality)**: Event schema versioned; validation chống duplicate/out-of-order ở mức phù hợp.
- **NFR-15 (Compliance-readiness)**: Thiết kế có privacy-by-design để phù hợp Luật Bảo vệ dữ liệu cá nhân và quản lý dữ liệu giáo dục.
