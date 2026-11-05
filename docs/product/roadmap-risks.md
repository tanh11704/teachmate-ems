# Roadmap & Risk Register

## 16-week roadmap
- **Tuần 1**: Chốt problem statement, scope, stakeholder; nghiên cứu CBT/đối thủ; chuẩn hóa đề cương.
- **Tuần 2**: SRS, domain model, kiến trúc tổng thể, ADR, thiết kế database/event schema.
- **Tuần 3**: IAM, tenant, organization, RBAC, nền tảng project/CI/CD.
- **Tuần 4**: Classroom + curriculum/concept taxonomy + enrollment.
- **Tuần 5**: Teacher-owned question bank v1, simplified private lifecycle, provenance, platform curriculum, AI-assisted import và bulk taxonomy confirmation.
- **Tuần 6**: Assessment authoring + common/personalized modes + repetition policy + assignment/scoring domain.
- **Tuần 7**: CBT client: timer, autosave, navigator, flag/review, reconnect.
- **Tuần 8**: Telemetry + Kafka + ClickHouse + event dashboard; milestone platform vertical slice.
- **Tuần 9**: Tiền xử lý EdNet/synthetic pilot; baseline BKT/DKT/SAKT; experiment tracking.
- **Tuần 10**: BAKT v1 + ablation + model serving; tích hợp student state.
- **Tuần 11**: IRT 1PL/2PL + item/ability estimation; adaptive item policy.
- **Tuần 12**: Teacher intelligence, Student Twin, radar/heatmap, adaptive assignment và intervention loop.
- **Tuần 13**: Exam Replay, exam-integrity review, reporting/regrade; chỉ bắt đầu parent/subscription/marketplace/teacher-discovery prototype nếu Product MVP và Research Intelligence vertical slice đã ổn định.
- **Tuần 14**: Security hardening, privacy, observability, integration/E2E testing.
- **Tuần 15**: k6 load test, model evaluation, benchmark, fix bottleneck, data/result freeze.
- **Tuần 16**: Hoàn thiện báo cáo, demo dataset, slide, video backup, rehearsal bảo vệ.

## Risks
- **RISK-01** | Scope quá lớn | Rất cao | Tier A/B/C; freeze Tier A; B/C chỉ support/prototype nếu trễ.
- **RISK-02** | Không đủ dữ liệu Việt Nam | Cao | Train/benchmark bằng EdNet/synthetic; pilot local cho validation; không claim generalization quá mức.
- **RISK-03** | BAKT không vượt baseline | Trung bình | Research vẫn có giá trị nếu report trung thực; ablation/calibration; cải tiến feature/gating.
- **RISK-04** | IRT thiếu sample/item | Cao | Dùng simulated/pilot parameter; chỉ calibrate item đủ sample; tách demonstration và production claim.
- **RISK-05** | Kafka/ClickHouse tăng complexity | Trung bình | Feature flag, local compose, fallback queue; ưu tiên vertical slice.
- **RISK-06** | Import PDF/DOCX không ổn định | Cao | Giữ Tier A vì ảnh hưởng adoption; field confidence, unresolved queue, bulk confirm, manual correction và giới hạn format được công bố rõ.
- **RISK-07** | Dữ liệu học sinh vị thành niên | Cao | Data minimization, pseudonymization, consent/notice, không thu PII không cần thiết.
- **RISK-08** | Tenant data leak | Rất cao | tenant_id enforcement, integration tests, authorization policy, audit.
- **RISK-09** | AI inference outage | Trung bình | Rule-based fallback; không chặn exam flow.
- **RISK-10** | Demo mạng/VPS lỗi | Cao | Local demo stack + recorded backup video + seed data.
- **RISK-11** | Performance không đạt target | Trung bình | Benchmark sớm tuần 8/12; profiling; async/event batching.
- **RISK-12** | Không đủ thời gian báo cáo | Cao | Living documentation; freeze result tuần 15; generated diagrams/tables từ source.
- **RISK-13** | Integrity detection gây false positive | Rất cao | Chỉ tạo risk signal; evidence + confidence; teacher review; không auto-sanction; đo false-positive rate.
- **RISK-14** | OCR/AI import sai đáp án hoặc công thức | Cao | Field-level confidence; unresolved state; bắt buộc teacher confirmation; giữ source provenance.
- **RISK-15** | Radar tạo cảm giác chính xác giả | Cao | Hiển thị sample size/uncertainty; khóa insight khi dữ liệu thiếu; tách mastery và behavior dimensions.
- **RISK-16** | Personalized exam thiếu công bằng/coverage | Cao | Policy version, teacher preview, curriculum constraints, exposure control và outcome evaluation.
- **RISK-17** | Rò rỉ đáp án/nội dung marketplace | Cao | Preview redaction, entitlement ở API, signed URL ngắn hạn, watermark/audit và exposure monitoring.
- **RISK-18** | Tranh chấp quyền sở hữu nội dung | Cao | Provenance, distribution-right declaration, review workflow, takedown và versioned license terms.
- **RISK-19** | Payment xác nhận trùng/sai trạng thái | Cao | Idempotency key, signed webhook, order state machine, ledger/audit và reconciliation.
- **RISK-20** | IRT/Student Twin tạo cảm giác chính xác khi thiếu dữ liệu | Rất cao | Maturity state, minimum sample, prior/simple-stat fallback, uncertainty và không hiển thị kết luận số khi insufficient data.
- **RISK-21** | Scope phụ làm trễ core assessment | Rất cao | Gate parent/subscription/marketplace sau end-to-end Product MVP; demo chính không phụ thuộc các module này.
- **RISK-22** | Lộ vị trí hoặc liên hệ của giáo viên/học sinh | Rất cao | Opt-in, marker vị trí làm mờ, guardian-led contact, RBAC, retention và security tests cho public API.
- **RISK-23** | Hồ sơ giả hoặc liên hệ spam | Cao | Profile review, report/moderation, rate limit và teacher hide/block controls.
