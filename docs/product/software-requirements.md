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
- **FR-IAM-01** - Hệ thống cho phép đăng ký/đăng nhập và quản lý access/refresh token. Đăng ký bằng mật khẩu cần xác minh email trước khi kích hoạt tài khoản (TM-170).
- **FR-IAM-02** - Hỗ trợ RBAC với System Admin, Org Owner/Manager, Teacher, Reviewer, Student, Parent.
- **FR-IAM-03** - Mọi dữ liệu nghiệp vụ phải gắn tenant và được kiểm tra tenant isolation.
- **FR-IAM-04** - Cho phép mời thành viên bằng link/code và quản lý trạng thái membership.
- **FR-IAM-05** - Ghi audit log cho hành động nhạy cảm: role, question approval, assessment publish, model deploy.
- **FR-IAM-06** - Sau khi giáo viên cá nhân xác minh email hoặc đăng nhập Google hợp lệ, hệ thống tự tạo Personal Workspace mặc định; giáo viên có thể tham gia organization khác sau đó mà không phải hiểu hoặc cấu hình tenant trong onboarding.

### Classroom
- **FR-CLS-01** - Giáo viên tạo, cập nhật, lưu trữ và nhân bản lớp.
- **FR-CLS-02** - Thêm học sinh bằng code, invitation hoặc import danh sách; lưu joinedAt server-side và enrollment status. Không bắt buộc Diagnostic khi join lớp mới/lớp đang học; NEW hoặc chưa có evidence không phải lý do từ chối enrollment hợp lệ.
- **FR-CLS-03** - Tạo nhóm học sinh thủ công hoặc từ đề xuất AI.
- **FR-CLS-04** - Theo dõi lịch sử lớp theo academic year và enrollment.
- **FR-CLS-05** - Cho phép teacher assistant/đồng giáo viên theo quyền được cấp.

### Curriculum & Knowledge Graph
- **FR-CUR-01** - Quản lý Program > Subject > Topic > Concept/Skill.
- **FR-CUR-02** - Khai báo prerequisite giữa các concept.
- **FR-CUR-03** - Mapping câu hỏi tới một hoặc nhiều concept.
- **FR-CUR-04** - Version curriculum để không phá dữ liệu cũ.
- **FR-CUR-05** - Platform cung cấp sẵn curriculum/concept taxonomy; AI đề xuất mapping khi import với confidence, cho phép bulk-confirm nhóm high-confidence và bắt giáo viên xử lý các mapping unresolved/low-confidence.

### Question Bank
- **FR-QB-01** - Tạo câu hỏi multiple choice, true/false, short answer; kiến trúc mở cho loại khác.
- **FR-QB-02** - Hỗ trợ versioning và lifecycle theo ownership: teacher-private dùng Draft > Ready > Archived; organization/platform/marketplace dùng Draft > Review > Approved > Pilot > Calibrated > Production > Retired.
- **FR-QB-03** - Lưu metadata do giáo viên khai báo: expected time, cognitive level, source, author, concept; difficulty thực nghiệm được dẫn xuất từ kết quả làm bài.
- **FR-QB-04** - Lưu psychometric parameters và item statistics sau khi đủ dữ liệu.
- **FR-QB-05** - Tìm kiếm/lọc theo subject, concept, difficulty, status, quality, exposure.
- **FR-QB-06** - Import question source và có bước human review trước production.
- **FR-QB-07** - Theo dõi usage/exposure để giảm lặp câu.
- **FR-QB-08** - Mỗi câu hỏi phải có ownership/visibility (teacher private, shared, organization, platform) và trace được source document, source exam, import batch, page và version.
- **FR-QB-09** - Import PDF/DOCX có AI/OCR hỗ trợ tách câu hỏi, loại câu, options, hình/công thức, đáp án và taxonomy; từng trường có confidence, high-confidence được bulk-confirm và unresolved/low-confidence bắt buộc teacher review. Không tìm thấy đáp án thì yêu cầu giáo viên nhập trước khi Ready/approve.

### Assessment & CBT
- **FR-AS-01** - Tạo homework, quiz, diagnostic, mock exam, timed drill và adaptive practice.
- **FR-AS-02** - Tạo đề theo blueprint về concept và distribution độ khó.
- **FR-AS-03** - Publish assessment tới lớp/nhóm/cá nhân; không tự giao lại toàn bộ đề lịch sử khi học sinh join muộn. Danh sách và thao tác mở đề phải kiểm tra current enrollment, target, availability và deadline; không tự mở lại bài hết hạn.
- **FR-AS-04** - Giáo viên chọn Common Benchmark Exam (cùng snapshot để đánh giá cohort) hoặc Personalized Improvement Exam (đề riêng trên phạm vi concept có evidence đạt policy). Khi insufficient data, dùng Common Benchmark/assessment chung phù hợp, không tự yêu cầu Diagnostic. Kiểm tra eligibility từng học sinh/concept kể cả trong nhóm; preview nêu lý do đủ/thiếu evidence và không gắn nhãn personalized variant là benchmark tương đương.
- **FR-AS-05** - Giáo viên cấu hình repetition policy: unseen-only, allow-repeat, previously-incorrect, mixed ratio, minimum reuse interval và exposure limit.
- **FR-AS-06** - Sau kỳ thi, hệ thống cung cấp item analysis: difficulty thực tế, discrimination, distractor, blueprint coverage và cảnh báo câu hỏi/đáp án có vấn đề.
- **FR-AS-07** - Giáo viên có quyền tùy chọn tạo/chọn và giao Diagnostic bổ sung cho học sinh vào muộn, chỉ theo concept lớp đã dạy để đánh giá khả năng theo kịp và nhu cầu ôn tập; không tự tạo/giao từ NEW hoặc join. Không có concept, thiếu câu hỏi hoặc giáo viên bỏ qua thì không tạo Diagnostic rỗng và không cản enrollment/bài chung.
- **FR-AS-08** - MVP cho giáo viên chọn/xác nhận concept đã dạy trong flow tạo/chọn Diagnostic; lưu phạm vi, người xác nhận và thời điểm. Tách nội dung đã dạy với nội dung đã đánh giá; không suy đã dạy từ việc giao đề. Module class coverage tự động và quản lý lịch học không phải dependency bắt buộc của luồng này.
- **FR-AS-09** - Backend kiểm tra quyền quản lý lớp, membership, tenant và tài nguyên khi giao/xem kết quả; không tin owner, maturity hoặc eligibility từ frontend.
- **FR-CBT-01** - CBT client có timer, question navigator, flag, review, autosave.
- **FR-CBT-02** - Hỗ trợ reconnect/resume trong giới hạn policy.
- **FR-CBT-03** - Submit sử dụng idempotency để ngăn xử lý trùng.
- **FR-CBT-04** - Tier A tự chấm multiple choice, true/false và short answer theo exact/normalized rule, đồng thời lưu raw answer + normalized answer. Essay hoặc câu cần đánh giá chủ quan phải đi qua manual grading Tier B.
- **FR-CBT-05** - Ghi behavioral telemetry như open, select, change, skip, revisit, flag, submit.
- **FR-CBT-06** - Cho phép live monitor trạng thái session ở mức cơ bản.
- **FR-CBT-07** - Thu thập exam-integrity signals phù hợp như tab blur, fullscreen exit, copy/paste, concurrent session, device/IP change, abnormal speed và suspicious answer similarity.
- **FR-CBT-08** - Hệ thống chỉ đưa ra integrity risk kèm evidence/confidence; giáo viên review và kết luận Explained/Suspicious/Confirmed trước khi invalidate hoặc yêu cầu thi lại. Không tự động kết luận gian lận.
- **FR-CBT-09** - Giáo viên có thể xử lý incident: pause/resume, gia hạn thời gian, cho phép reconnect/retake, invalidate attempt và ghi lý do/audit.
- **FR-CBT-10** - Hỗ trợ accommodation theo học sinh: thêm thời gian, font/contrast, break policy và reconnect policy riêng.
- **FR-CBT-11** - Học sinh có thể phản hồi câu hỏi/sự cố; giáo viên hoặc reviewer xử lý, sửa đáp án và regrade khi cần.

### Analytics & Student Twin
- **FR-AN-01** - Tạo longitudinal profile với maturity NEW / INSUFFICIENT_DATA / EMERGING / ESTABLISHED theo policy về số lượng, chất lượng và độ mới evidence. NEW chỉ biểu thị chưa có evidence đáng tin cậy, không bắt buộc Diagnostic. Baseline và chuyển maturity dựa kết quả hợp lệ/đạt quality gates từ quiz, homework, mock exam, benchmark hoặc Diagnostic tùy chọn; một lần submit không tự chứng nhận đủ dữ liệu. Không hiển thị mastery như kết luận chính xác khi evidence chưa đạt ngưỡng.
- **FR-AN-02** - Hiển thị mastery theo concept, ability, behavior indicators và trajectory; maturity có thể khác giữa các concept, kèm source, sample size, chất lượng, as-of và policy version. Không suy yếu từ thiếu kết quả hoặc kết luận yếu lâu dài từ một bài ngắn điểm thấp.
- **FR-AN-03** - Class heatmap cho phép lọc học sinh theo weakness/risk.
- **FR-AN-04** - Exam Replay tái dựng timeline từ telemetry.
- **FR-AN-05** - Tạo CBT Readiness profile theo knowledge, pace, stability, review efficiency.
- **FR-AN-06** - Analytics phải trace được bằng evidence thay vì chỉ có kết luận AI.
- **FR-AN-07** - Hiển thị radar chart riêng cho concept mastery và CBT readiness; hỗ trợ student view, class aggregate, confidence/sample size và drill-down tới evidence.
- **FR-AN-08** - Giáo viên tạo intervention plan từ insight, giao hành động/bài luyện, đặt deadline và theo dõi before/after outcome.
- **FR-AN-09** - Hỗ trợ cohort comparison giữa lớp/nhóm/giai đoạn và học sinh với chính mình, có privacy guard và thống kê phân bố phù hợp.

### AI Intelligence
- **FR-AI-01** - BAKT dự đoán xác suất trả lời đúng tiếp theo từ chuỗi interaction.
- **FR-AI-02** - BAKT xuất representation/mastery proxy theo concept phục vụ downstream.
- **FR-AI-03** - IRT dùng cold-start ladder: teacher/prior difficulty + simple statistics, sau đó 1PL và chỉ dùng 2PL khi item đạt sample/quality threshold; UI luôn hiển thị sample, confidence và model maturity.
- **FR-AI-04** - Adaptive engine chọn câu dựa trên information, weakness, curriculum coverage, exposure và workload.
- **FR-AI-05** - Teacher luôn có quyền accept/modify/reject khuyến nghị.
- **FR-AI-06** - Model inference phải gắn model version và feature version để audit.
- **FR-AI-07** - Có baseline và experiment tracking để chứng minh model custom vượt/khác baseline.
- **FR-AI-08** - Có cơ chế fallback rule-based khi AI service không sẵn sàng, ghi provenance và confidence phù hợp. Thiếu evidence thì dùng bài chung, không quảng bá fallback là cá nhân hóa đáng tin cậy; mọi personalized draft vẫn cần giáo viên duyệt trước publish/assign.
- **FR-AI-09** - AI/rule engine phát hiện learning/process anomalies như abnormal pace, unstable answers, ineffective review, guessing pattern và prerequisite gap; mọi insight phải có evidence, confidence và provenance.
- **FR-AI-10** - Theo dõi recommendation outcome: teacher acceptance/modification, student completion, mastery change, radar balance và workload reduction.

### Reporting & Business
- **FR-REP-01** - Sinh báo cáo cá nhân và báo cáo lớp.
- **FR-REP-02** - Cho phép export PDF/CSV ở mức triển khai phù hợp.
- **FR-REP-03** - Hỗ trợ manual grading, score override có lý do, bulk regrade sau khi sửa đáp án và audit/notification khi kết quả thay đổi.
- **FR-BIZ-01** - Meter active students theo tenant và chu kỳ billing.
- **FR-BIZ-02** - Học sinh trong lớp được sử dụng feature theo plan của giáo viên/tổ chức, không cần tự thanh toán.
- **FR-BIZ-03** - Plan/quota có thể cấu hình theo teacher/center/enterprise.

### Curated Question Marketplace
- **FR-MKT-01** - System Admin/Content Admin tạo bộ câu hỏi từ các câu hỏi platform-owned, cấu hình tên, mô tả, môn, khối, curriculum coverage, số câu, phiên bản và ảnh đại diện.
- **FR-MKT-02** - Bộ câu hỏi phải qua review trước khi Published; chỉ nội dung có quyền phân phối hợp lệ mới được đưa vào catalog.
- **FR-MKT-03** - Admin cấu hình giá, tiền tệ, thời hạn bán, trạng thái Draft/Review/Published/Unlisted/Retired và license terms; thay đổi giá không làm đổi đơn hàng đã tạo.
- **FR-MKT-04** - Giáo viên tìm kiếm, lọc và xem chi tiết/preview giới hạn của bộ câu hỏi trước khi mua, nhưng không được xem đáp án hoặc toàn bộ nội dung chưa được cấp quyền.
- **FR-MKT-05** - Giáo viên tạo order và hoàn tất purchase qua payment abstraction; giai đoạn chưa tích hợp cổng thanh toán cho phép admin xác nhận thanh toán thủ công có audit.
- **FR-MKT-06** - Purchase thành công cấp license/entitlement bất biến cho giáo viên hoặc organization; bộ câu hỏi xuất hiện trong thư viện đã mua và có thể dùng để tạo assessment theo điều khoản license.
- **FR-MKT-07** - Hệ thống lưu order, payment status, price snapshot, license, invoice/reference, refund/revoke reason và lịch sử giao dịch; webhook/payment callback phải idempotent.
- **FR-MKT-08** - Câu hỏi mua không chuyển quyền sở hữu cho giáo viên; việc clone/edit/export/share lại phải tuân theo license và luôn trace được pack/version nguồn.

### Tìm giáo viên dạy thêm gần học sinh
- **FR-DISC-01** - Giáo viên chủ động tạo hồ sơ dạy thêm công khai gồm tên hiển thị, môn học, khối, hình thức học, khu vực và địa điểm nhận học sinh; hồ sơ chỉ xuất hiện sau khi giáo viên bật công khai và qua bước kiểm duyệt phù hợp.
- **FR-DISC-02** - Giáo viên chọn địa điểm dạy được phép công khai và độ chính xác hiển thị; không mặc định lấy hoặc hiển thị địa chỉ nhà, vị trí thời gian thực hay tọa độ chính xác.
- **FR-DISC-03** - Phụ huynh/học sinh tìm giáo viên theo khu vực hoặc vị trí được cho phép, bán kính, môn học, khối và hình thức học; kết quả có danh sách và bản đồ với vị trí đã làm mờ theo mức giáo viên chọn.
- **FR-DISC-04** - Trang chi tiết giáo viên hiển thị thông tin do giáo viên xác nhận, khu vực dạy, lịch nhận học sinh, mức học phí tham khảo nếu có và trạng thái còn nhận học sinh; không công bố thông tin liên hệ riêng tư mặc định.
- **FR-DISC-05** - Phụ huynh hoặc người giám hộ gửi yêu cầu liên hệ/đăng ký học; học sinh chưa thành niên không mở luồng liên hệ trực tiếp nếu chưa có điều kiện đồng ý/quyền đại diện phù hợp.
- **FR-DISC-06** - Giáo viên có thể xem, phản hồi, từ chối và đóng yêu cầu; có thể tạm ẩn hồ sơ hoặc ngừng nhận học sinh bất kỳ lúc nào.
- **FR-DISC-07** - Hệ thống hỗ trợ báo cáo hồ sơ sai lệch/quấy rối, kiểm duyệt và chống spam; không mặc định xếp hạng giáo viên theo điểm học sinh hoặc dữ liệu lớp riêng tư.

### Admin & Operations
- **FR-ADM-01** - Quản trị tenant, user, feature flag, content-admin permission và abuse moderation.
- **FR-ADM-02** - Theo dõi model versions và trạng thái deployment.
- **FR-ADM-03** - Theo dõi service health, event lag, API latency và error rate.
- **FR-ADM-04** - Cho phép truy vết audit từ user action tới business event/model output.

## Enrollment, baseline và cold-start — phạm vi MVP

- **Lớp mới:** giáo viên tạo lớp → học sinh join → học và nhận assessment chung → kết quả hợp lệ tích lũy baseline → cá nhân hóa khi đủ evidence. Không có Diagnostic gate khi bắt đầu học.
- **Vào muộn:** giáo viên xác định concept đã dạy → tùy chọn giao bài bổ sung → xem baseline theo phạm vi đã kiểm tra → hỗ trợ ôn tập. Giáo viên có thể bỏ qua nếu học sinh đã học ở nơi khác.
- Tách enrollment/joinedAt, class learning progress, student maturity và diagnostic eligibility; không dùng một khái niệm thay cho các khái niệm còn lại. MVP chỉ xác nhận phạm vi concept trong flow Diagnostic, không xây LMS hoặc bắt buộc prerequisite graph xuyên khối.
- Ngưỡng số lượng/chất lượng/độ mới evidence và chuyển maturity cần PO + Research chốt qua pilot (D13); không tự đặt số hoặc coi các decision độc lập D11/D15 đã được phê duyệt.
- Truy vết Jira: TM-138 (late-join Diagnostic), TM-139 (modes), TM-76 (maturity), TM-37 (enrollment), TM-59/TM-60 (assignment/eligibility), TM-95/TM-96 (personalization), TM-118 (E2E). Đây là yêu cầu cần triển khai/kiểm chứng, không phải xác nhận code đã hoàn thành.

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
- **NFR-16 (Human Review)**: Insight học tập, integrity risk, AI-imported content và adaptive assignment không được tạo quyết định bất lợi tự động nếu chưa qua người có thẩm quyền review.
- **NFR-17 (Fairness)**: Radar/cohort comparison và integrity scoring phải hiển thị uncertainty, sample size và tránh so sánh/kết luận khi dữ liệu không đủ.
- **NFR-18 (Graceful Degradation)**: Start/save/submit/score và xem xác nhận kết quả không phụ thuộc đồng bộ vào Kafka, ClickHouse, BAKT, IRT hoặc recommendation; AI/analytics xử lý sau event và có retry/fallback.
- **NFR-19 (Location Privacy)**: Chỉ lưu/hiển thị vị trí cần cho tìm kiếm sau khi giáo viên đồng ý; giới hạn độ chính xác công khai, thời gian lưu truy vấn vị trí và quyền truy cập dữ liệu liên hệ, đặc biệt với học sinh chưa thành niên.
