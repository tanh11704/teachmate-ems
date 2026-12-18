# TeachMate documentation

Tài liệu được nhóm theo mục đích thay vì đánh số tuần tự. Bắt đầu từ trang này để tránh phải tìm các file liên quan ở nhiều vị trí.

## Product

- [Project charter](product/project-charter.md)
- [Software requirements](product/software-requirements.md)
- [Feature inventory](product/FEATURE_INVENTORY.md)
- [TM-185 — Guardian Consent AC3](product/guardian-consent-ac3-follow-up.md) — DEFERRED TO TM-185; TM-171 scope waiver approved, original AC3 not passed.
- [Business and product model](product/business-and-product.md)
- [Roadmap and risks](product/roadmap-risks.md)
- [Demo and thesis defense](product/demo-defense.md)

## Architecture

- [System architecture](architecture/system-architecture.md)
- [Data, event and API design](architecture/data-event-api.md)
- [Architecture decision records](adr/)
- [Guardian link access across workspaces](adr/0009-guardian-link-access.md)
- [Enrollment access across workspaces](adr/0007-classroom-enrollment-access.md)
- [Account anonymization strategy (proposed)](adr/0008-account-anonymization-strategy.md)

## Engineering

- [Hồ sơ tiến triển học sinh — TM-76](engineering/student-twin.md)
- [Student and parent onboarding](engineering/student-parent-onboarding.md) — ACCOUNT contexts, legacy reclassification and guardian-consent design boundaries and rollout blockers (TM-171).
- [Đồng ý của người giám hộ](engineering/guardian-consent.md) — API TM-185, ranh giới xử lý và điều kiện rollout.
- [Role-based access control](engineering/role-based-access-control.md)
- [Gói dịch vụ và quyền dùng](engineering/subscription-plans.md)
- [Cờ tính năng vận hành](engineering/feature-flags.md)
- [Refresh token rotation](engineering/refresh-token-rotation.md)
- [Email verification and safe Google linking](engineering/email-verification.md)
- [Teacher personal workspace](engineering/teacher-personal-workspace.md)
- [Classroom enrollment](engineering/classroom-enrollment.md)
- [Tenant context and isolation](engineering/tenant-context-and-isolation.md)
- [API protection controls](engineering/api-protection-controls.md)
- [Tiếp nhận telemetry hành vi CBT](engineering/telemetry-ingestion.md)
- [Organization profile](engineering/organization-profile.md)
- [Guardian links](engineering/guardian-links.md)
- [Organization member invitations](engineering/organization-member-invitations.md)
- [Quản lý vai trò và trạng thái thành viên](engineering/organization-membership-management.md).
- [Shared profile media](engineering/shared-profile-media.md)
- [Question metadata](engineering/question-metadata.md)
- [Assessment policies](engineering/assessment-policies.md)
- [Soạn đề bằng chọn câu thủ công](engineering/assessment-composition.md)
- [Sinh đề từ ma trận (TM-56)](engineering/assessment-blueprint.md)
- [Phát hành đề (TM-58)](engineering/assessment-publication.md)
- [Phân tích câu hỏi sau kỳ thi (TM-144)](engineering/assessment-item-analysis.md)
- [Giao bài bất biến (TM-59)](engineering/assessment-assignment.md)
- [Bài được giao cho học sinh (TM-60)](engineering/student-assignments.md)
- [Bắt đầu và đọc lượt làm bài (TM-61)](engineering/attempt-start.md)
- [Chấm tự động và xem kết quả bài làm (TM-67)](engineering/attempt-scoring.md)
- [Phản hồi câu hỏi và chấm lại (TM-143)](engineering/attempt-regrade.md)
- [Ghi telemetry hành vi CBT (TM-69)](engineering/cbt-telemetry.md)
- [Curriculum knowledge graph](engineering/curriculum-knowledge-graph.md)

## Process

- [Working agreement — Jira, DoR/DoD](process/working-agreement.md)
- [Decision register — Jira backlog](process/decision-register.md)

## Quality

- [Sprint 1 report — Jira/code review, 17/10/2026](quality/sprint-1-report-2026-10-17.md)
- [Test, security and performance strategy](quality/test-security-performance.md)
- [Security regression tests](quality/security-regression-tests.md)
- [Contract test suite](quality/contract-test-suite.md)

## Operations and research

- [DevOps and MLOps](operations/devops-mlops.md)
- [Triển khai môi trường demo](operations/deployment.md)
- [Giám sát và xử lý cảnh báo](operations/observability.md)
- [AI research plan](research/ai-research-plan.md)
- [Giao thức chạy baseline BKT, DKT và SAKT](research/kt-baselines.md)
- [Giao thức hiệu chỉnh IRT theo bậc](research/irt-calibration.md)
- [Research source log](research/source-log.md)

Các executable contract nằm trong `contracts/`; tài liệu Jira và script đồng bộ backlog nằm trong `docs/jira/` ở môi trường quản trị dự án.

- [Quản trị tenant và tài khoản (TM-109)](engineering/platform-administration.md)
- [Kiểm duyệt lạm dụng (TM-111)](engineering/abuse-moderation.md)
- [Truy vết audit xuyên hệ thống (TM-112)](engineering/audit-trail.md)

- [Thông báo giao bài và tùy chọn tài khoản — TM-103/TM-104](engineering/assignment-notifications.md)
