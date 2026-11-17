# Gói dịch vụ và quyền dùng

**Gói dịch vụ** có mã ổn định, tên và đối tượng: TEACHER dành cho workspace PERSONAL; CENTER/ENTERPRISE dành cho ORGANIZATION. Điều khoản gồm các tính năng được bật và đủ mọi hạn mức trong danh mục; tính năng không bật mặc định bị từ chối. Hạn mức là số nguyên không âm hoặc không giới hạn, không dùng số âm làm ký hiệu.

**Phiên bản** giữ điều khoản và ghi chú thay đổi tại một thời điểm. Tạo gói đồng thời tạo phiên bản 1; đổi điều khoản phải nối phiên bản mới, không sửa/xóa phiên bản cũ. Mỗi thao tác quản trị thành công ghi audit bất biến với người thực hiện, thời gian và dữ liệu trước/sau trong cùng transaction.

**Ngày hiệu lực** lưu theo UTC, nhập/hiển thị theo Asia/Ho_Chi_Minh. Bỏ effectiveFrom nghĩa là áp dụng ngay bằng giờ server; không gửi giờ trình duyệt cho trường hợp này. Ngày hẹn phải từ hiện tại và sau phiên bản mới nhất. Phiên bản hiện hành có ngày hiệu lực lớn nhất không vượt quá thời điểm xem; phiên bản tương lai chưa được áp dụng. Khi đến hạn, các workspace dùng gói chuyển sang điều khoản mới.

**Q6 — chống gửi trùng và sửa chồng:** tạo gói dùng mã unique; gửi lại trả 409 PLAN_CODE_TAKEN. Tạo phiên bản bắt buộc gửi expectedLatestVersion ≥ 1 bằng phiên bản mới nhất đang xem; lệch với server trả 409 PLAN_VERSION_CONFLICT. Hai POST này không dùng Idempotency-Key. UI khóa nút khi đang gửi; gặp 409 thì thông báo và tải lại chi tiết trước khi thử tiếp.

**R6 — không khóa chức năng lõi và học sinh:** lớp học, ghi danh, soạn câu hỏi thủ công, soạn đề thủ công và mọi thao tác của học sinh không nằm trong danh mục tính năng có thể khóa. Học sinh hưởng quyền theo workspace ghi danh, không phải mua gói riêng.

**Hạ hạn mức không bao giờ xóa dữ liệu.** TM-106 sẽ kiểm tra quyền dùng và chặn thêm mới khi vượt hạn mức, không xóa hay khóa dữ liệu đang có. TM-105 chỉ định nghĩa gói/quyền dùng; không đếm usage hoặc chặn API. Cách đếm học sinh hoạt động thuộc TM-107.

**Gói mặc định khác subscription:** admin chọn gói mặc định cho PERSONAL và ORGANIZATION, có kiểm tra đúng đối tượng. Đây là lựa chọn dùng khi chưa có subscription riêng. TM-108 sẽ quản lý subscription/gán gói cho từng workspace và cho phép gói riêng ghi đè mặc định; trạng thái trial/active/paused/expired/cancelled, giá và hóa đơn không được triển khai trong TM-105.

**Quản trị:** API quản lý gói yêu cầu SYSTEM_MANAGE; entitlement theo workspace có contract SUBSCRIPTION_READ. Học sinh/phụ huynh không được xem màn quản lý gói.
Học sinh/phụ huynh gọi `GET /subscription/entitlement` trong workspace của mình nhận HTTP 403.
