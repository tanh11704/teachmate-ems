# Hướng dẫn đóng góp cho TeachMate EMS

Tài liệu này dành cho thành viên phát triển một **feature trọn luồng**: làm rõ yêu cầu, cập nhật contract, xây dựng backend và UI liên quan, kiểm thử, rồi bàn giao trên Jira. Không chia một Story thành việc riêng cho BE/FE chỉ để giao cho hai người khác nhau; nếu cần phối hợp, dùng subtask kỹ thuật dưới cùng một Story và giữ một người chịu trách nhiệm tích hợp.

Trước khi code hoặc review, đọc và tuân thủ [Code Rules](RULES.md). `RULES.md` là chuẩn kỹ thuật bắt buộc; tài liệu này mô tả quy trình đóng góp và thực thi Story.

## 1. Trước khi nhận việc

1. Đọc [README](README.md) để cài môi trường và chạy project. Đối chiếu yêu cầu với [SRS](docs/product/software-requirements.md), [feature inventory](docs/product/FEATURE_INVENTORY.md) và [kiến trúc](docs/architecture/system-architecture.md).
2. Chọn một Story trong Sprint/backlog Jira, kiểm tra Epic/feature, mức ưu tiên, dependencies và acceptance criteria. Nếu Story chưa đủ rõ để kiểm thử, thảo luận với người phụ trách sản phẩm và cập nhật Story trước khi code.
3. Chỉ nhận Story khi đủ năng lực hoàn thành cả contract, backend, UI, tích hợp và test trong phạm vi Story. Nếu quá lớn, đề xuất tách thành các lát cắt nghiệp vụ độc lập, mỗi lát cắt có kết quả quan sát được.
4. Gán chính mình làm assignee; chuyển trạng thái sang **In Progress** khi bắt đầu. Tên trạng thái thực tế có thể khác tùy workflow Jira; dùng trạng thái tương ứng trên board, không tạo trạng thái mới tùy tiện.

Một Story nên viết theo dạng: `As a <actor>, I want <capability>, so that <outcome>`. Acceptance criteria phải mô tả hành vi kiểm thử được, gồm quyền truy cập, trạng thái lỗi/biên và ảnh hưởng tới dữ liệu nếu có. Nêu rõ web nào chịu tác động: teacher, student, parent; có thể là nhiều web.

## 2. Quy trình branch và pull request

```bash
git switch develop
git pull --ff-only
git switch -c feature/TM-123-short-description
```

Thay `TM-123` bằng Jira issue key thật. Dùng `fix/`, `docs/` hoặc `chore/` khi phù hợp. Không push trực tiếp lên `develop` hoặc `main`; mở pull request từ branch của Story. Commit nhỏ, có ý nghĩa. Tránh commit `.env`, token, dữ liệu cá nhân, file build hoặc dependency đã cài.

PR vào `develop` cần có: link Jira Story, mục tiêu và phạm vi, các thay đổi contract/database, ảnh hoặc video cho UI nếu hữu ích, cách kiểm thử, kết quả các lệnh kiểm tra, và rủi ro/migration còn lại. Nếu một PR phục vụ nhiều Story, liệt kê rõ từng key và lý do; ưu tiên một PR có thể review cho một lát cắt nghiệp vụ. Commit dùng Conventional Commits theo module, ví dụ `feat(assessment): add preview`; Jira key nằm trong tên branch và PR, không dùng làm module của commit.

### Cách merge và release

Repo dùng hai nhánh dài hạn. Mỗi nhánh chỉ cho phép một cách merge, và GitHub Rulesets bắt buộc điều này:

| Loại thay đổi | Nhánh nguồn → đích      | Cách merge                | Rule trên nhánh đích                                    |
| ------------- | ----------------------- | ------------------------- | ------------------------------------------------------- |
| Feature / fix | `feature/*` → `develop` | **Squash and merge**      | Chỉ cho squash, bắt lịch sử tuyến tính, chặn force push |
| Release       | `develop` → `main`      | **Create a merge commit** | Chỉ cho merge commit, chặn force push                   |
| Hotfix gấp    | `hotfix/*` → `main`     | **Create a merge commit** | Như trên                                                |

Cả hai nhánh đều bắt buộc qua ba CI check `Compose contracts`, `Frontend quality`, `Backend quality`. Rebase merge bị tắt cho cả repo.

- **Release:** mở PR thẳng từ `develop` vào `main` và chọn _Create a merge commit_. Không tạo nhánh `release/*`, không cần đồng bộ `main` ngược về `develop` sau khi release. Không squash PR release: squash sẽ làm `main` và `develop` lệch lịch sử, và lần release sau sẽ bị conflict giả.
- **Hotfix:** tạo `hotfix/TM-123-mo-ta` từ `main`, mở PR vào `main`. Sau khi merge, đưa thay đổi về `develop`: tạo nhánh mới từ `develop`, chạy `git cherry-pick -m 1 <sha merge commit của PR hotfix trên main>`, rồi mở PR vào `develop` và squash. Ở lần release tiếp theo, Git nhận ra hai thay đổi giống nhau nên thường merge không bị conflict. PR hotfix vào `main` tạo ra merge commit, mà Git không cherry-pick được merge commit nếu thiếu `-m 1`. Tuỳ chọn này lấy parent thứ nhất (`main`) làm gốc, nên toàn bộ thay đổi của hotfix được gom vào một commit.
- Nhánh feature được phép rebase rồi `git push --force-with-lease` để cập nhật theo `develop`. Không force push lên `develop` hay `main`.

> **Reset develop ngày 2026-11-24.** Sau release #82, `develop` đã được đặt lại bằng `main` (`a3ef014`). SHA cũ của `develop` là `ee4a9c9`. Nếu nhánh local của bạn tạo trước thời điểm này, cập nhật như sau:
>
> ```bash
> git fetch origin
> git switch develop && git reset --hard origin/develop
> # với mỗi feature branch đang làm dở:
> git rebase --onto origin/develop ee4a9c9 feature/ten-nhanh
> git push --force-with-lease
> ```
>
> Nếu bỏ qua bước này, PR từ nhánh cũ sẽ mang lại các commit từ trước khi reset.

## 3. Coding theo feature

### Contract và dữ liệu

- Trước khi nối UI với backend, xác định request/response, lỗi, quyền và trạng thái nghiệp vụ. Cập nhật REST contract trong `contracts/openapi/`; event công khai trong `contracts/asyncapi/` và `contracts/schemas/events/` khi có thay đổi.
- Không tự ý đổi contract đã dùng bởi web khác. Nếu breaking change, thống nhất migration/compatibility trong Story và PR.
- Thay đổi schema database bằng Flyway migration mới trong `apps/core-service/src/main/resources/db/migration/`; không sửa migration đã được áp dụng ở môi trường dùng chung.

### Backend

- Đặt nghiệp vụ vào bounded context tương ứng trong `apps/core-service`. Giữ hướng phụ thuộc `adapter -> application -> domain`; domain không phụ thuộc Spring/JPA/REST DTO.
- Không truy cập trực tiếp repository/bảng của module khác. Kiểm tra quyền và tenant ở boundary; viết test cho happy path, validation, forbidden/cross-tenant và lỗi quan trọng.
- Event/AI chỉ đưa ra bằng chứng hoặc gợi ý ở những luồng cần giáo viên xác nhận; không tự kết luận gian lận hoặc tự xuất bản nội dung AI chưa được duyệt.

### Frontend

- Code UI theo `src/features/<feature>/` của web tương ứng (`apps/teacher-web`, `apps/student-web`, `apps/parent-web`). Đặt API call trong `api/` hoặc `packages/api-client`, không gọi `fetch` trực tiếp từ page/component.
- Chỉ đưa component/type vào `packages/ui` hoặc `packages/shared-types` khi thực sự dùng chung. Ba web có layout và phong cách riêng, không chia sẻ cả màn hình nghiệp vụ chỉ vì dữ liệu giống nhau.
- Bao gồm loading, empty, error, permission-denied, responsive và keyboard/accessibility phù hợp. Không đưa secret vào biến `VITE_` vì giá trị đó có mặt trong bundle frontend.

### Thư viện và định dạng

Chạy lệnh tại root để cập nhật `pnpm-lock.yaml` chung:

```bash
pnpm --filter @teachmate/teacher-web add <package-name>
pnpm --filter @teachmate/student-web add <package-name>
pnpm --filter @teachmate/parent-web add <package-name>
```

Chỉ thêm dependency vào app/package sử dụng nó; giải thích thư viện mới có ảnh hưởng đáng kể trong PR. Dùng `pnpm format` cho các file do Prettier quản lý và `cd apps/core-service && ./mvnw spotless:apply` cho Java. Tránh format hàng loạt file không liên quan trong cùng PR.

## 4. Kiểm thử trước khi mở PR

Chạy tối thiểu các kiểm tra liên quan; trước khi xin review, ưu tiên chạy toàn bộ gate giống CI:

```bash
make check
```

Lệnh này kiểm tra Prettier, OpenAPI/event contracts, ESLint, TypeScript, Vitest, build web, Spotless và Maven `verify`. Backend integration test cần Docker/OrbStack cho Testcontainers. Nếu không thể chạy một bước, ghi rõ bước nào, nguyên nhân và bằng chứng kiểm tra thay thế trong PR; ba required CI checks vẫn phải đạt trước khi merge. Xem [mục lục tài liệu](docs/README.md).

Kiểm thử thủ công theo acceptance criteria trên đúng web/role. Với feature nhiều web, kiểm tra luồng end-to-end và quyền truy cập chéo. Với API/event/database, thêm test tương ứng và cập nhật tài liệu/contract trong cùng PR.

## 5. Thực thi Story trên Jira

| Thời điểm                 | Việc cần làm trên Jira                                                                                                                |
| ------------------------- | ------------------------------------------------------------------------------------------------------------------------------------- |
| Trước khi code            | Xác nhận Story, Epic, Sprint, assignee, dependency, acceptance criteria và mức ưu tiên.                                               |
| Đang làm                  | Chuyển **In Progress**; cập nhật tiến độ hoặc blocker có tác động tới Sprint. Link branch/PR nếu Jira chưa tự liên kết qua issue key. |
| Sẵn sàng review           | Chuyển sang trạng thái review tương ứng; đính kèm PR và cách kiểm thử, nêu rõ acceptance criteria đã đạt/chưa đạt.                    |
| Sau khi merge và xác nhận | Chuyển **Done** theo quy tắc của team; không đóng chỉ vì code đã được push nếu CI, review hoặc tiêu chí nghiệm thu còn thiếu.         |

Blocker phải được ghi ngay trên Story: điều gì đang chặn, ai/cái gì cần quyết định, tác động tới Sprint và phương án đề xuất. Nếu phát sinh phạm vi mới, tạo Story/bug riêng và liên kết với Story gốc; không lặng lẽ mở rộng acceptance criteria sau khi bắt đầu. Bug phát hiện trong lúc làm Story và cần để hoàn thành tiêu chí thì sửa trong Story; bug độc lập nên có issue riêng.

Không tự ý sửa hàng loạt Sprint, Story Points, Epic hoặc trạng thái bằng script/API khi chưa có thỏa thuận của team. Nếu dùng automation Jira, chạy chế độ dry-run trước, kiểm tra số lượng issue và thay đổi dự kiến; chỉ chạy apply khi mục tiêu và quyền thực hiện đã rõ. Không dán `JIRA_API_TOKEN` vào issue, PR, log hoặc ảnh chụp màn hình.

## 6. Definition of Done

Một Story chỉ được coi là hoàn tất khi:

- Acceptance criteria được xác nhận trên luồng người dùng thực tế; xử lý cả quyền, lỗi và trạng thái biên liên quan.
- Contract, backend, frontend, migration/event và tài liệu cần thiết đã đồng bộ trong phạm vi Story.
- Test tự động phù hợp đã có; kiểm tra local và CI đạt, PR được review và merge.
- Jira có link PR, ghi chú kiểm thử và không còn blocker chưa xử lý. Nếu có phần cố ý chưa làm, tạo issue tiếp nối thay vì đánh dấu ngầm là hoàn thành.

CD deploy lên môi trường demo sau khi CI trên `main` thành công (xem [deployment](docs/operations/deployment.md)). Story được merge vào `develop` chỉ lên demo khi `develop` được release sang `main`, vì vậy `Done` không đồng nghĩa đã chạy trên demo.
