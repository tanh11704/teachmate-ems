# ADR-006: Curated question marketplace and license boundary

Status: Accepted

## Context

Platform admin cần có thể biên soạn và bán bộ câu hỏi cho giáo viên. Nội dung, giao dịch và quyền sử dụng có vòng đời khác nhau; payment provider cũng có thể thay đổi.

## Decision

- `questionbank` sở hữu câu hỏi, pack version, provenance và content-review state.
- `marketplace` sở hữu catalog projection, price, order và license state.
- `payment-adapter` cô lập manual confirmation ở MVP và provider webhook ở production.
- Purchase cấp license cho teacher hoặc organization, không chuyển ownership của câu hỏi.
- Order giữ price/currency/license snapshot; payment confirmation và license grant phải idempotent.
- License được kiểm tra ở server khi xem nội dung và dùng câu hỏi để tạo assessment; UI không phải security boundary.
- Pack bị unlist/retire hoặc license bị revoke không được xóa lịch sử/audit và không làm thay đổi assessment snapshot đã publish.

## Consequences

- Có thể kiểm chứng marketplace trước khi tích hợp cổng thanh toán production.
- Cần transactional outbox, reconciliation job và audit xuyên suốt order → payment → license.
- Preview phải redact đáp án/nội dung đủ để giảm rò rỉ; distribution rights và takedown workflow là điều kiện trước khi publish.
