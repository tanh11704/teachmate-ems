# Organization profile

Organization profile thuộc tenant workspace có `type = ORGANIZATION`. Tài khoản tạo tổ chức được gán membership `ORG_OWNER`; các lần đọc và cập nhật tiếp theo bắt buộc dùng `X-Tenant-Id` và permission theo đúng workspace.

## API

| Method | Endpoint | Quyền |
| --- | --- | --- |
| `POST` | `/api/v1/organizations` | Teacher, Organization Owner hoặc Organization Manager |
| `GET` | `/api/v1/organizations/current` | `ORGANIZATION_READ` trong tenant đang chọn |
| `PUT` | `/api/v1/organizations/current` | `ORGANIZATION_MANAGE` trong tenant đang chọn |

Request/response chính thức nằm trong `contracts/openapi/openapi-skeleton.yaml`. API trả success envelope chung; validation và domain error dùng RFC Problem Details bằng tiếng Việt.

## Dữ liệu và UI

Hồ sơ dùng bảng `organization.workspaces`, gồm tên, slug duy nhất, mô tả, email, điện thoại, website HTTPS, địa chỉ và timestamps. Migration là `V202609250001__add_organization_profiles.sql`.

Educator portal có route `/organization`. Tài khoản chưa có tổ chức có thể tạo hồ sơ; owner/manager có `ORGANIZATION_MANAGE` có thể cập nhật; thành viên chỉ có `ORGANIZATION_READ` chỉ được xem. Sau khi tạo, frontend làm mới session để token nhận membership `ORG_OWNER` mới.

## Kiểm thử

`OrganizationProfileTests` kiểm tra tạo, persistence, owner membership, đọc/cập nhật và chặn cross-tenant access. Contract examples kiểm tra cả ba operation với OpenAPI.
