# Demo bảo vệ đồ án: BAKT + CAT trong TeachMate

Trang "Luyện tập (Demo)" của student-web gọi ai-service để:

- dự đoán khả năng làm đúng câu tiếp theo (BAKT-noid, ensemble 3 seed);
- ước lượng mức thành thạo từng chủ đề (IRT 1PL phân cấp);
- chọn câu tiếp theo (CAT, chiến lược MI-own).

Model nằm sẵn trong repo, ở `apps/ai-service/models/bakt-noid-eedi-demo-v1/`, và ai-service tự nạp từ đó.
Máy nào checkout nhánh `demo/bakt-defense` cũng chạy được demo.
Muốn dùng model khác thì truyền `--bundle <thư mục>` hoặc đặt biến `TEACHMATE_BAKT_BUNDLE`.

Model học từ dữ liệu Eedi (CC BY-NC-ND 4.0): chỉ dùng để demo và báo cáo trước hội đồng, phi thương mại, không dùng cho học sinh thật.

## Các script

| Lệnh                                                                                 | Việc làm                                                                                                                                                                                                                 |
| ------------------------------------------------------------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `node scripts/demo-defence/start.mjs`                                                | Kiểm tra máy, bật Docker (Postgres, Redis, MinIO), chạy core-service, auth-web, student-web, ai-service và hộp thư giả, chờ tất cả sẵn sàng rồi tự kiểm tra (smoke test). Giữ cửa sổ này mở. Ctrl+C để tắt các ứng dụng. |
| `node scripts/demo-defence/start.mjs --check`                                        | Chỉ chạy phần kiểm tra trên các ứng dụng đang chạy.                                                                                                                                                                      |
| `node scripts/demo-defence/create-student.mjs --email <email> --password <mật khẩu>` | Tạo và xác minh sẵn một tài khoản học sinh (mật khẩu ≥ 12 ký tự). Chạy khi `start.mjs` đang mở.                                                                                                                          |

Log của từng ứng dụng và hộp thư giả (`mail.log`) nằm ở `%TEMP%\teachmate-defence-demo\`.

Trong demo, mail xác minh không gửi ra ngoài: `start.mjs` bật mail của core-service và trỏ SMTP về một hộp thư giả ở cổng 1025.

## Hôm trước ngày bảo vệ

- [ ] Trên laptop: `git clone` repo (hoặc `git fetch`), `git checkout demo/bakt-defense`; `pnpm install`; trong `apps/ai-service` chạy `uv sync --frozen`.
- [ ] Cài sẵn: Docker Desktop, Node + pnpm, uv, JDK cho core-service.
- [ ] Có `.env` ở gốc repo và `apps/core-service/src/main/resources/application-local.yaml`: chạy `make bootstrap`, hoặc chép từ `.env.example` và `application-local.example.yaml`. Không commit hai file này.
- [ ] `start.mjs` in dòng `✓ item_params.json có: độ khó câu đã hiệu chỉnh`. Nếu không thấy, demo vẫn chạy nhưng dùng độ khó theo 3 mức.
- [ ] Docker Desktop đang chạy; các cổng 8080, 5174, 5176, 8765, 1025 còn trống.
- [ ] Chạy `start.mjs`, chờ dòng **SẴN SÀNG**, mọi mục kiểm tra đều ✓.
- [ ] Tạo **2 tài khoản học sinh** bằng `create-student.mjs` (một để demo, một dự phòng). Ghi email và mật khẩu ra giấy.
- [ ] Đăng nhập thử, làm hết một lượt luyện tập (19 câu) theo kịch bản bên dưới.
- [ ] Quay video màn hình lượt làm thử đó làm bản dự phòng.
- [ ] Chép file báo cáo `bakt_report.html` (repo nghiên cứu, `results/bakt/08_report/`) sang laptop và mở sẵn trong trình duyệt.
- [ ] Tắt thông báo hệ điều hành, tắt chế độ ngủ, cắm sạc.

## Sáng ngày bảo vệ (khoảng 15 phút trước)

1. Mở Docker Desktop, chờ báo "running".
2. Chạy `node scripts/demo-defence/start.mjs`. core-service mất khoảng 1 phút.
3. Thấy **SẴN SÀNG** và mọi mục ✓ thì mở trình duyệt:
   - đăng nhập tại http://localhost:5176/login bằng tài khoản đã tạo;
   - **chờ về trang chủ học sinh** (http://localhost:5174/) rồi mới mở http://localhost:5174/practice. Mở `/practice` khi đăng nhập chưa xong sẽ bị đưa lại trang đăng nhập.
4. Để sẵn ở câu đầu tiên. Không bấm "Làm lại từ đầu" nhiều lần trước giờ trình bày.

## Kịch bản demo (khoảng 3 phút)

1. **Giới thiệu khung cảnh báo** ở đầu trang: mô hình học từ Eedi, chỉ dùng cho demo.
2. **Trả lời đúng các câu thuộc 3 chủ đề đầu, sai các câu thuộc 3 chủ đề sau.** Vừa làm vừa chỉ:
   - "Khả năng làm đúng" (dự đoán của BAKT) tăng khi đúng liên tiếp, giảm khi sai liên tiếp;
   - chú thích "Câu tiếp theo do CAT chọn (MI-own)" cho biết cách chọn câu; chủ đề còn chưa chắc sẽ được hỏi lại.
3. **Màn hình kết quả:** các chủ đề yếu được gắn "⚠ Cần ôn". Chú thích cuối trang ghi nguồn độ khó: "hiệu chỉnh IRT (dữ liệu giả)".
4. **Chuyển sang file báo cáo** nếu hội đồng hỏi số liệu: so sánh mô hình, null test, mô phỏng CAT (vì sao chọn 19 câu).

## Câu hỏi hay gặp

- **"Đúng 2/2 câu mà mức thành thạo chủ đề lại giảm?"** Mức thành thạo dùng IRT phân cấp: các chủ đề có chung một năng lực tổng (tương quan ρ ≈ 0,78). Sai nhiều ở chủ đề khác kéo năng lực tổng xuống, nên kéo theo cả chủ đề này. Thứ hạng giữa các chủ đề vẫn đúng.
- **"Sao không dùng BAKT để tính mức thành thạo?"** Head chủ đề của BAKT gần như không phân biệt được các chủ đề, nên phần đó dùng IRT. BAKT chỉ dùng để dự đoán câu tiếp theo.
- **"Độ khó các câu lấy ở đâu?"** Hiệu chỉnh bằng pipeline `irt-calibrate` của ai-service trên 2000 học sinh **giả** (tương quan 0,998 với độ khó thật, RMSE 0,08). Khi có dữ liệu thật (pilot) thì chạy lại đúng quy trình đó.
- **"Vì sao 19 câu?"** Là số câu nhỏ nhất mà F1 phát hiện chủ đề yếu đạt ≥ 95% so với khi làm cả ngân hàng câu (mô phỏng 3000 học sinh giả).

## Khi có sự cố

| Hiện tượng                     | Cách xử lý                                                                                                                    |
| ------------------------------ | ----------------------------------------------------------------------------------------------------------------------------- |
| `start.mjs` báo cổng đang bận  | Tắt ứng dụng cũ đang chiếm cổng, hoặc nếu chính các ứng dụng demo đang chạy thì dùng `--check`.                               |
| core-service không lên         | Xem `%TEMP%\teachmate-defence-demo\core-service.log`. Lỗi sai mật khẩu Postgres nghĩa là `.env` không khớp với volume Docker. |
| Trang Luyện tập báo lỗi gọi AI | Xem `ai-service.log`; chạy `start.mjs --check` để biết mục nào hỏng.                                                          |
| Đăng nhập không được           | Dùng tài khoản dự phòng. Nếu cả hai đều hỏng, chiếu video dự phòng.                                                           |
| Máy treo / mất thời gian       | Chiếu video dự phòng và file báo cáo HTML (cả hai chạy không cần mạng).                                                       |

## Tắt sau buổi demo

- Ctrl+C trong cửa sổ `start.mjs`: tắt core-service, các trang web, ai-service, hộp thư giả.
- Docker vẫn chạy. Muốn tắt: `docker compose --env-file .env -f infrastructure/compose.yaml --profile cache --profile objects down`. Lệnh này **giữ** dữ liệu. Không dùng `make reset` (xóa dữ liệu).
