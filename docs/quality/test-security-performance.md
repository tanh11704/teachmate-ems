# Test / Security / Performance Plan

## Test pyramid
- Unit: JUnit/Mockito, pytest.
- Integration: Testcontainers.
- Frontend: Vitest.
- E2E: Playwright.
- Performance: k6.
- Contract: OpenAPI/Event schema tests.

## Critical security tests
- Tenant isolation / IDOR.
- RBAC.
- Idempotent submit.
- Rate limiting.
- Input/file validation.
- Audit trail.
- Parent-child and co-teacher scoped authorization.
- Integrity risk cannot automatically invalidate an attempt.
- Exam incident actions require permission, reason and audit.
- Imported content cannot become Approved when required fields or teacher confirmation are missing.
- Chỉ Content Admin được tạo/publish/đổi giá pack; giáo viên không thể truy cập nội dung/đáp án chưa mua bằng IDOR.
- Payment callback và license grant phải idempotent; price snapshot không thay đổi khi giá catalog đổi.
- Refund/revoke và mọi xác nhận thanh toán thủ công phải có permission, reason và audit.

Security regression đang chạy trong backend quality gate được mô tả tại
[`security-regression-tests.md`](security-regression-tests.md). Mỗi tenant-owned API mới phải có
case allowed, cross-tenant, forged tenant header và direct-object reference. Permission phải được đánh
giá theo workspace; quan hệ business như parent-child hoặc co-teacher vẫn phải được kiểm tra độc lập.

## Exam integrity tests

- Capture tab blur/fullscreen/copy-paste/concurrent-session signals with consistent timestamps.
- Detect impossible speed and suspicious similarity using configurable thresholds and evidence.
- Verify shared network/IP alone never creates a confirmed cheating conclusion.
- Verify teacher can mark Explained/Suspicious/Confirmed and every decision is audited.
- Verify retake/invalidate actions notify affected student and preserve original attempt evidence.
- Evaluate false-positive rate on synthetic normal and suspicious scenarios.

## AI import tests

- PDF/DOCX with multi-column layout, images, formulas, answer key and missing answer key.
- Field-level confidence and explicit unresolved-field state.
- Duplicate detection against teacher and organization question banks.
- Teacher corrections preserved as provenance and new version.
- Malicious/oversized/corrupted file validation.

## Performance scenarios
- Concurrent CBT users.
- Telemetry event batching.
- Submit spike at exam end.
- AI inference throughput.
- Teacher analytics query latency.
- PDF/OCR import throughput and maximum supported document size.
- Integrity signal ingestion and class-level review query latency.
- Marketplace catalog/search, checkout burst và concurrent entitlement checks khi tạo assessment.

## Marketplace tests

- Pack chỉ publish khi mọi item/version và distribution right hợp lệ.
- Preview che đáp án và giới hạn nội dung; purchased library chỉ trả về pack thuộc buyer scope.
- Order state machine từ Pending đến Confirmed/Failed/Cancelled/Refunded không cho transition trái phép.
- Callback trùng hoặc đến sai thứ tự không tạo hai license hay ghi nhận thanh toán hai lần.
- Teacher dùng được câu hỏi đã mua trong assessment nhưng không thể đổi ownership hoặc chia sẻ vượt license.
- Pack unlisted/retired không phá assessment snapshot đã publish; refund/revoke tuân theo policy đã công bố.

## Teacher discovery tests

- Chưa opt-in hoặc hồ sơ chưa được duyệt thì không xuất hiện trên danh sách, map hoặc API công khai.
- Public response không lộ địa chỉ/tọa độ chính xác, số điện thoại hay dữ liệu lớp/học sinh; kiểm tra truy vấn viewport và IDOR.
- Bộ lọc khu vực, bán kính, môn, khối và trạng thái nhận học sinh cho kết quả nhất quán giữa list và map.
- Luồng học sinh chưa thành niên không thể gửi yêu cầu liên hệ trực tiếp khi chưa có quyền người giám hộ phù hợp.
- Rate limit, chống spam, report/moderation và khả năng tạm ẩn hồ sơ có hiệu lực ngay.

Targets in planning documents are not claimed results until benchmarked.

## Cold-start and graceful-degradation tests

- Maturity NEW / INSUFFICIENT_DATA / EMERGING / ESTABLISHED cập nhật theo evidence policy, có thể khác nhau giữa các concept; không render mastery giả chính xác hoặc ép chuyển state sau một bài Diagnostic.
- Lớp mới: teacher tạo lớp → student join NEW → nhận/làm bài chung → tích lũy baseline; không có Diagnostic gate hoặc tự tạo/giao Diagnostic.
- Vào muộn: teacher xác nhận concept đã dạy → tùy chọn giao bài bổ sung → xem baseline chỉ theo scope đã đánh giá. Không tự giao toàn bộ bài lịch sử/mở lại đề hết hạn.
- Không có concept đã dạy, thiếu câu hỏi, teacher skip hoặc học sinh đã học ở nơi khác: vẫn join/nhận bài chung, không tạo Diagnostic rỗng; không coi thiếu evidence/một điểm thấp ngắn hạn là yếu lâu dài.
- Kết quả hợp lệ từ quiz/homework/mock exam/benchmark tích lũy baseline mà không cần Diagnostic; fixtures dùng policy/version rõ ràng, không đặt ngưỡng nghiên cứu tùy ý.
- Insufficient evidence dùng Common Benchmark/bài chung; personalized draft chỉ trên concept đủ evidence, kiểm tra từng học sinh trong nhóm và vẫn chờ teacher review. Fallback không được gắn nhãn cá nhân hóa đáng tin cậy khi chưa đủ evidence.
- Tách taught progress với assessed coverage; việc giao/làm bài không tự đánh dấu concept đã dạy. Scope xác nhận cho Diagnostic có người xác nhận/thời điểm.
- Cross-tenant, ngoài lớp, forged owner/maturity/eligibility và assignment ngoài availability bị backend từ chối ở cả list/open/assign/result. Truy vết E2E: TM-118; nghiệp vụ TM-138/TM-139/TM-76/TM-37/TM-59/TM-60/TM-95/TM-96.
- Item ít response chỉ dùng prior/simple statistics; 1PL/2PL bị chặn cho tới khi đạt sample và quality gate.
- Kafka, ClickHouse hoặc AI service unavailable không chặn start, autosave, submit, scoring và confirmation; outbox/retry xử lý downstream sau khi phục hồi.
- Submit spike đo latency ở durable core response riêng với analytics/AI completion latency.
- PostgreSQL question search phải được benchmark trước khi bật OpenSearch profile.
