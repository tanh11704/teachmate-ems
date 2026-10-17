# Refresh token rotation

ExamTwin dùng access token JWT ngắn hạn và refresh token opaque để duy trì phiên đăng nhập mà không
lưu credential dài hạn trong JavaScript.

## Luồng phiên đăng nhập

1. Đăng ký, đăng nhập, Google Sign-In hoặc đổi authorization code trả access token trong JSON.
2. Backend sinh refresh token ngẫu nhiên 256 bit và gửi qua cookie `HttpOnly`.
3. Frontend giữ access token trong memory và gọi `POST /api/v1/auth/refresh` trước khi JWT
   hết hạn. Khi tải lại trang, portal khôi phục phiên qua refresh cookie; credential cũ trong
   `sessionStorage` được xóa để chuyển đổi an toàn.
4. Mỗi lần refresh, backend vô hiệu token cũ, sinh token thay thế trong cùng một family và cập nhật
   cookie.
5. `POST /api/v1/auth/logout` thu hồi toàn bộ family hiện tại và xóa cookie.

## Mô hình an toàn

- PostgreSQL chỉ lưu SHA-256 của refresh token; raw token không được ghi log hoặc trả trong JSON.
- Cookie có `HttpOnly`, `SameSite=Strict`, path `/api/v1/auth` và mặc định có `Secure`.
- Khi một token đã rotate bị dùng lại, toàn bộ family bị revoke để giới hạn thiệt hại do token bị
  đánh cắp.
- Refresh token mặc định sống 30 ngày nhưng không được gia hạn vượt khỏi chính sách cấu hình của
  từng token mới.
- Access token vẫn là nguồn xác thực API; refresh endpoint chỉ dùng cookie và không chấp nhận bearer
  token thay thế.

## Cấu hình

| Biến | Mặc định | Ý nghĩa |
| --- | --- | --- |
| `AUTH_REFRESH_TOKEN_TTL` | `P30D` | TTL theo định dạng ISO-8601 Duration |
| `AUTH_REFRESH_COOKIE_NAME` | `teachmate_refresh` | Tên cookie |
| `AUTH_REFRESH_COOKIE_SECURE` | `true` | Chỉ gửi cookie qua HTTPS |
| `AUTH_REFRESH_COOKIE_SAME_SITE` | `Strict` | Chính sách SameSite |

Môi trường local dùng HTTP phải đặt `AUTH_REFRESH_COOKIE_SECURE=false`. Production phải giữ `true`,
dùng HTTPS và chỉ cho phép các origin cụ thể qua CORS.

## Vận hành

Bảng `identity.refresh_tokens` hỗ trợ rotation, reuse detection và revoke theo family. Không truy vấn
hay hiển thị `token_hash` trong giao diện quản trị. Sau này có thể bổ sung màn hình quản lý thiết bị
bằng metadata riêng (thiết bị, IP đã rút gọn, lần dùng cuối) mà không làm lộ token.

## Dùng chung phiên giữa các portal

Các portal phải gọi cùng một API host qua `VITE_API_BASE_URL` với `credentials: include`.
Cookie host-only thuộc API, không thuộc portal; không cần mở rộng `Domain` cho các subdomain.
Với HTTPS và các portal cùng site (ví dụ `teacher.example.test`, `student.example.test` và
`api.example.test`), `SameSite=Strict` vẫn gửi cookie tới API. Cấu hình `AUTH_ALLOWED_ORIGINS`
phải liệt kê chính xác từng origin portal; CORS cho phép credential. Local dùng cùng hostname
`localhost` với các port khác nhau, không trộn `localhost` và `127.0.0.1`.

Logout thu hồi refresh-token family và xóa cookie với cùng path/thuộc tính lúc cấp. Access token
JWT đã cấp vẫn có hiệu lực đến khi hết hạn; các portal khác mất khả năng refresh khi family bị
thu hồi. Không dùng access token đã hết hạn để gọi refresh; endpoint chỉ cần refresh cookie.

## Đối chiếu TM-28 với e95c36b (PR #11)

| AC | Bằng chứng trong repository |
| --- | --- |
| AC1 | `AuthService.refresh` khóa token, cấp JWT và cookie mới, đánh dấu token cũ đã rotate; `AuthJourneyTests.refreshTokenIsHttpOnlyRotatedAndReuseRevokesTheWholeFamily` kiểm tra rotation; `expiredAccessTokenCanBeReplacedUsingOnlyTheRefreshCookie` kiểm tra JWT hết hạn. |
| AC2 | Logout revoke cả family, xóa cookie; cùng journey test xác nhận không thể refresh lại. |
| AC3 | `RefreshTokenCookieFactory` áp dụng HttpOnly, Secure, SameSite, path cho cả cấp và xóa; `anotherAllowedPortalCanRefreshTheSharedApiCookie` kiểm tra credentialed CORS từ hai origin portal. Access token chỉ giữ trong memory. |
| AC4 | Journey tests kiểm tra reuse làm revoke token thay thế, cookie thiếu/giả/hết hạn và token sau logout trả 401. `accountLockedAfterSessionIssuanceCannotRefresh` kiểm tra cả SUSPENDED và DISABLED sau khi đã cấp session. |

Trạng thái Jira giữ nguyên trong đợt triển khai này. Review PR, CI xanh, demo trên HTTPS với các
origin portal thực tế và PO nghiệm thu vẫn là các bước bắt buộc trước khi chuyển Done theo
working agreement.

Các lệnh kiểm chứng cho TM-28:

```sh
./apps/core-service/mvnw -f apps/core-service/pom.xml -Dtest=AuthJourneyTests,RefreshTokenCookieFactoryTests test
pnpm exec vitest run packages/auth/src/index.test.ts
pnpm typecheck:web
pnpm lint:web
pnpm build:web
```

## Kịch bản demo trình duyệt trên HTTPS (AC3)

Đây là kịch bản cần chạy trên môi trường triển khai, chưa phải kết quả demo đã xác nhận.
Dùng tài khoản test có quyền vào hai portal, hai portal cùng site và cùng API host;
đưa cả hai origin vào `AUTH_ALLOWED_ORIGINS`, giữ `AUTH_REFRESH_COOKIE_SECURE=true`.

1. Mở cửa sổ trình duyệt mới, đăng nhập qua Identity rồi mở portal thứ nhất.
2. Trong DevTools → Application → Cookies của API, xác nhận cookie có HttpOnly, Secure,
   SameSite=Strict và Path=/api/v1/auth. Không chụp giá trị cookie hoặc JWT.
3. Trong Console của portal, chạy đoạn dưới với URL API của môi trường test:

   ```js
   const api = "https://api.example.test"; // Thay bằng API của môi trường test.
   const result = await fetch(`${api}/api/v1/auth/refresh`, {
     method: "POST",
     credentials: "include",
   });
   console.assert(result.status === 200, "Refresh phải thành công");
   ```

4. Mở portal thứ hai qua luồng chuyển portal của Identity, không nhập lại mật khẩu.
   Chạy cùng đoạn script trong Console portal thứ hai: phải trả 200. Trong Network,
   xác nhận response có cookie mới, Access-Control-Allow-Origin khớp origin hiện tại
   và Access-Control-Allow-Credentials=true. Không sao chép giá trị token vào biên bản.
5. Logout ở portal thứ hai. Trong Console, gọi lại refresh như trên và xác nhận 401;
   cookie đã bị xóa. Tab cũ có thể giữ access JWT đến expiry, nhưng không refresh được.
6. Ghi lại origin, browser/version, thời điểm và ảnh đã che dữ liệu nhạy cảm cùng kết quả
   từng bước để PO nghiệm thu. Test CORS tự động không thay thế kiểm tra cookie của browser.

Bằng chứng CI cho commit `0490bbe` (PR #35):
[CI run 39019849235](https://github.com/tanh11704/teachmate-ems/actions/runs/39019849235)
đã đạt Compose contracts, Frontend quality và Backend quality. Commit bổ sung test phải có
CI riêng đạt trước khi merge; kết quả cũ không chứng minh cho commit mới.
