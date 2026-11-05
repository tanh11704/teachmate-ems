# Working agreement — Jira backlog TM

Quy ước chung cho mọi issue trong Jira project **TM**. Description của từng issue chỉ ghi phần riêng của issue đó và trỏ về trang này cho các quy tắc chung.

## Cách viết issue

### Story

| Mục | Nội dung | Bắt buộc |
| --- | --- | --- |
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
| --- | --- |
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

## Quy tắc Diagnostic và baseline

Thống nhất ngày 17/10/2026 (ExamTwin). Áp dụng cho TM-37, TM-59, TM-60, TM-76, TM-95, TM-96, TM-118, TM-138, TM-139.

1. **Diagnostic là tùy chọn của giáo viên**, dành cho học sinh vào lớp khi lớp đã học một phần nội dung. Hệ thống không tự tạo / giao Diagnostic khi học sinh tham gia lớp hay khi trạng thái là NEW.
2. **Tách bốn khái niệm**: độ trưởng thành dữ liệu của học sinh (maturity), tiến độ học của lớp, enrollment / `joinedAt`, và điều kiện được làm Diagnostic. Không dùng một trạng thái thay cho trạng thái khác.
3. **NEW chỉ có nghĩa là chưa có bằng chứng đánh giá đáng tin cậy**, không có nghĩa là học yếu. Một bài ngắn điểm thấp không đủ để kết luận yếu lâu dài.
4. **Chỉ cá nhân hóa trên concept đủ bằng chứng** theo policy; thiếu dữ liệu thì dùng Common Benchmark / bài chung. Ngưỡng số lượng, chất lượng, độ mới của bằng chứng do PO + Research chốt (D13), không tự đặt số.
5. **MVP**: giáo viên tự chọn và xác nhận các concept lớp đã dạy khi tạo Diagnostic; lưu phạm vi, người xác nhận, thời điểm. Không suy ra "đã dạy" từ đề thi hay kết quả. Theo dõi tiến độ tự động là mở rộng sau MVP.
6. **Backend tự kiểm tra** membership, quyền quản lý lớp, tenant; không tin owner, maturity hay eligibility do client gửi.
7. MVP không phụ thuộc bắt buộc vào đồ thị tiên quyết xuyên khối, lịch học hay module độ phủ lớp.

## Quy tắc theo nhóm story

### Luồng làm bài (critical path)

Start / save / submit / score không phụ thuộc đồng bộ vào Kafka, ClickHouse, AI hay analytics. Khi các hệ thống này lỗi, học sinh vẫn làm bài, nộp bài và nhận điểm.

### Nghiên cứu và AI (EP11, EP12, EP13)

1. **Research gate**: story nghiên cứu Done khi đánh giá tái lập được và báo cáo trung thực giới hạn khoa học. Không ép mô hình phải vượt baseline khi dữ liệu không ủng hộ; kết quả âm tính vẫn được chấp nhận.
2. **Mọi kết quả AI kèm bằng chứng**: cỡ mẫu / maturity, phiên bản model / feature / policy. Thiếu dữ liệu thì fallback hoặc báo "chưa đủ dữ liệu", không hiển thị con số có vẻ chính xác.
3. **Giáo viên duyệt**: gợi ý của AI không tự trở thành bài giao khi giáo viên chưa duyệt.

### Marketplace (EP20)

1. License và thanh toán được kiểm tra ở backend, không dựa vào nút trên UI.
2. Order `PENDING` chưa phải đã thanh toán; license chỉ có sau khi thanh toán `CONFIRMED`.
3. Hoàn tiền / thu hồi không xóa audit, snapshot order hay đề đã phát hành.

### Tìm giáo viên (EP21)

1. Chỉ hiển thị hồ sơ giáo viên đã opt-in và được duyệt; mặc định `PRIVATE`.
2. Vị trí công khai luôn làm mờ; không công khai địa chỉ, số điện thoại khi chưa được phép.
3. Liên hệ đi qua người giám hộ; học sinh chưa thành niên không tự gửi liên hệ.
4. Có kiểm duyệt và rate limit; không dùng điểm số học sinh cho hồ sơ công khai.

### PoC tương lai (EP19)

Chỉ làm PoC có giới hạn thời gian khi bản release lõi đã đạt gate. Mỗi PoC kết thúc bằng quyết định go / no-go; phần production tách thành backlog sau. Không dùng các story này để chặn release.

## Decision register

Các quyết định D01 – D24 được tham chiếu từ issue nằm ở [decision-register.md](decision-register.md).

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
