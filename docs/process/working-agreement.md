# Working agreement — Jira backlog TM

Quy ước chung cho mọi issue trong Jira project **TM**. Description của từng issue chỉ ghi phần riêng của issue đó và trỏ về trang này cho các quy tắc chung.

## Cách viết issue

### Story

| Mục | Nội dung | Bắt buộc |
|---|---|---|
| Mục tiêu | "Là <vai trò>, tôi muốn <hành động> để <giá trị>." | Có |
| Phạm vi | Trong phạm vi / Ngoài phạm vi (trỏ tới issue khác nếu có) | Có |
| Acceptance Criteria | AC1, AC2… dạng Given / When / Then; mỗi AC kiểm thử được độc lập | Có |
| Quy tắc nghiệp vụ | Chỉ quy tắc riêng của story | Khi có |
| Ghi chú kỹ thuật | Module, API, trạng thái dữ liệu, tài liệu liên quan | Khi có |
| Câu hỏi mở | Quyết định chưa chốt, kèm người quyết định | Khi có |
| Bằng chứng nghiệm thu | PR, commit, test; chênh lệch so với AC nếu có | Khi Done |

Dependency được ghi bằng **Jira issue link** (`is blocked by` / `blocks` / `relates to`), không ghi trong description.

### Epic

Mục tiêu · Phạm vi (Trong / Ngoài) · Tiêu chí hoàn thành Epic · Story theo mức ưu tiên (Must / Should / Could) · Sprint liên quan.

### Label

Mỗi label là một giá trị riêng, không nối bằng `_`.

| Nhóm | Giá trị |
|---|---|
| Tier | `tier-a` (lõi đồ án), `tier-b` (mở rộng), `tier-c` (tương lai) |
| Tính chất | `vertical-slice`, `product-mvp`, `security`, `privacy`, `event-driven`, `contract`, `accessibility`, `performance` |
| Nghiên cứu / AI | `research`, `research-intelligence`, `mlops` |

## Quy tắc chung cho mọi API

Mọi story có API phải kiểm thử các quy tắc sau, kể cả khi description không nhắc lại:

1. **Validate input theo OpenAPI.** Lỗi trả `application/problem+json` có `code` và `correlationId`; không lộ stack trace, SQL hay secret.
2. **Tenant và quyền kiểm tra ở server.** API theo workspace dùng `TenantContext`, kiểm tra membership và permission phía server; không tin route guard hoặc dữ liệu client tự khai.
3. **Chống IDOR / cross-tenant.** Thiếu tenant → 400, tenant không thuộc về người dùng → 403, tài nguyên của tenant khác → 404.
4. **Không ghi PII, mật khẩu, token vào log.**
5. **Contract trước khi làm song song.** FE/BE/AI thống nhất payload, status code, enum và versioning tại refinement; link operationId OpenAPI/AsyncAPI vào issue.

## Definition of Ready

Một story được chuyển sang **Ready for Development** khi:

- PO đã duyệt Mục tiêu, Phạm vi và AC; các câu hỏi mở mức cao đã có quyết định.
- Dependency đã được link; contract đã có hoặc có mock contract có version.
- Dev/QA hiểu AC và có dữ liệu test.
- Đã estimate và làm xong được trong một sprint; biết ai demo.

## Definition of Done — Story

Một story chỉ được chuyển sang **Done** khi:

- [ ] Đạt **toàn bộ** AC. AC chưa đạt phải được PO ghi waiver và chuyển sang issue khác (link `relates to`).
- [ ] Có test tự động cho luồng chính và ít nhất một nhánh lỗi / quyền truy cập trong AC.
- [ ] API + database + UI (nếu có) tích hợp thật; kiểm tra loading / empty / error state.
- [ ] Contract, migration và tài liệu được cập nhật nếu liên quan.
- [ ] PR được review và CI xanh.
- [ ] Mục **Bằng chứng nghiệm thu** trong issue có link PR / commit, test và demo (ảnh hoặc script).
- [ ] PO xác nhận nghiệm thu.

Story đã Done trước ngày 17/10/2026 giữ nguyên trạng thái; khi sửa lại phần liên quan cần chạy regression theo DoD này.

## Definition of Done — Epic

- Các story **Must** đã Done theo DoD story; story Should/Could chưa làm có quyết định hoãn rõ ràng.
- Có demo xuyên suốt theo "Tiêu chí hoàn thành Epic".
- Có bằng chứng test đúng/sai quyền, dữ liệu lịch sử và kịch bản lỗi; không chặn luồng làm bài (start / save / submit / score).
- Không đóng Epic khi mới hoàn tất lớp kỹ thuật; PO xác nhận tại Sprint Review.
