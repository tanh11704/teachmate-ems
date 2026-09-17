# Roadmap & Risk Register

## 16-week roadmap
- **Tuần 1**: Chốt problem statement, scope, stakeholder; nghiên cứu CBT/đối thủ; chuẩn hóa đề cương.
- **Tuần 2**: SRS, domain model, kiến trúc tổng thể, ADR, thiết kế database/event schema.
- **Tuần 3**: IAM, tenant, organization, RBAC, nền tảng project/CI/CD.
- **Tuần 4**: Classroom + curriculum/concept taxonomy + enrollment.
- **Tuần 5**: Question bank v1, versioning, metadata, search cơ bản.
- **Tuần 6**: Assessment authoring + assignment + scoring domain.
- **Tuần 7**: CBT client: timer, autosave, navigator, flag/review, reconnect.
- **Tuần 8**: Telemetry + Kafka + ClickHouse + event dashboard; milestone platform vertical slice.
- **Tuần 9**: Tiền xử lý EdNet/synthetic pilot; baseline BKT/DKT/SAKT; experiment tracking.
- **Tuần 10**: BAKT v1 + ablation + model serving; tích hợp student state.
- **Tuần 11**: IRT 1PL/2PL + item/ability estimation; adaptive item policy.
- **Tuần 12**: Teacher intelligence, Student Twin, class heatmap, adaptive assignment.
- **Tuần 13**: Exam Replay, reporting, parent/basic subscription/admin support features.
- **Tuần 14**: Security hardening, privacy, observability, integration/E2E testing.
- **Tuần 15**: k6 load test, model evaluation, benchmark, fix bottleneck, data/result freeze.
- **Tuần 16**: Hoàn thiện báo cáo, demo dataset, slide, video backup, rehearsal bảo vệ.

## Risks
- **RISK-01** | Scope quá lớn | Rất cao | Tier A/B/C; freeze Tier A; B/C chỉ support/prototype nếu trễ.
- **RISK-02** | Không đủ dữ liệu Việt Nam | Cao | Train/benchmark bằng EdNet/synthetic; pilot local cho validation; không claim generalization quá mức.
- **RISK-03** | BAKT không vượt baseline | Trung bình | Research vẫn có giá trị nếu report trung thực; ablation/calibration; cải tiến feature/gating.
- **RISK-04** | IRT thiếu sample/item | Cao | Dùng simulated/pilot parameter; chỉ calibrate item đủ sample; tách demonstration và production claim.
- **RISK-05** | Kafka/ClickHouse tăng complexity | Trung bình | Feature flag, local compose, fallback queue; ưu tiên vertical slice.
- **RISK-06** | Import PDF/DOCX không ổn định | Trung bình | Tier B; cho manual question entry là đường chính.
- **RISK-07** | Dữ liệu học sinh vị thành niên | Cao | Data minimization, pseudonymization, consent/notice, không thu PII không cần thiết.
- **RISK-08** | Tenant data leak | Rất cao | tenant_id enforcement, integration tests, authorization policy, audit.
- **RISK-09** | AI inference outage | Trung bình | Rule-based fallback; không chặn exam flow.
- **RISK-10** | Demo mạng/VPS lỗi | Cao | Local demo stack + recorded backup video + seed data.
- **RISK-11** | Performance không đạt target | Trung bình | Benchmark sớm tuần 8/12; profiling; async/event batching.
- **RISK-12** | Không đủ thời gian báo cáo | Cao | Living documentation; freeze result tuần 15; generated diagrams/tables từ source.
