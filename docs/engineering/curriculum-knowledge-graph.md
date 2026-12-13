# Curriculum knowledge graph

EP05 (TM-5) gắn câu hỏi và đề thi với khung chương trình để phân tích học sinh hổng kiến thức ở đâu. TM-42 xây cây chương trình; TM-44 bổ sung ẩn concept và nhật ký thay đổi. Tài liệu này mô tả backend và quy ước cho các module sử dụng curriculum.

## Phạm vi theo story

| Story  | Nội dung                                                               | Trạng thái thiết kế                              |
| ------ | ---------------------------------------------------------------------- | ------------------------------------------------ |
| TM-42  | Cây Môn → Chương → Bài → Concept: tạo, sửa, sắp xếp, xóa, tìm theo môn | Đã triển khai backend                            |
| TM-44  | Ẩn/hiện concept, nhật ký thay đổi chương trình                         | Đã có backend và UI teacher; chờ nghiệm thu      |
| TM-43  | Quan hệ tiên quyết giữa concept, không chu trình                       | Đã có backend, UI teacher và admin; chờ nghiệm thu |
| TM-160 | Taxonomy nền tảng, seed và phát hành có phiên bản                      | Đã có backend, UI admin và teacher; Sinh 12 chờ rà |
| TM-45  | Gắn câu hỏi với concept có ID ổn định                                  | Đã triển khai backend và teacher-web             |
| TM-58  | Publish đề và snapshot nhãn concept                                    | Thuộc assessment, ngoài TM-44                    |
| TM-161 | Duyệt hàng loạt gợi ý concept do AI đề xuất                            | API hàng đợi, duyệt hàng loạt và duyệt từng câu |

## Mô hình

Bounded context `curriculum` sở hữu môn, chương, bài, concept và nhật ký thay đổi. Quan hệ tiên quyết và phát hành taxonomy là phần mở rộng của context này. Mapping câu hỏi ↔ concept thuộc `questionbank`; snapshot đề thuộc `assessment`. Context khác chỉ dùng public port hoặc event, không đọc bảng `curriculum`.

Cây có **bốn cấp cố định**:

| Cấp     | Domain                     | Bảng                  | Quy tắc                                            |
| ------- | -------------------------- | --------------------- | -------------------------------------------------- |
| Môn     | `Subject`                  | `curriculum.subjects` | Gốc của cây; tên, khối, bộ chương trình tùy chọn   |
| Chương  | `Topic` (`kind = CHAPTER`) | `curriculum.topics`   | Không có cha                                       |
| Bài học | `Topic` (`kind = LESSON`)  | `curriculum.topics`   | Cha là một Chương cùng môn                         |
| Concept | `Concept`                  | `curriculum.concepts` | Thuộc một Bài cùng môn; câu hỏi và AI dùng cấp này |

- "Chương trình" trong Jira (vd. GDPT 2018) là cột `subjects.framework`, không phải một cấp riêng.
- Chương và Bài dùng chung bảng `topics` vì có cùng hành vi (đổi tên, sắp xếp, xóa). Concept tách bảng riêng vì chỉ concept được câu hỏi, cạnh tiên quyết và gợi ý AI tham chiếu; FK tới `concepts` tự bảo đảm đúng cấp.
- Độ sâu cố định nên cây **không thể có chu trình**: Chương không có cha, cha của Bài phải là Chương, Concept chỉ thuộc Bài. Chu trình tiên quyết là bài toán riêng của TM-43.
- Concept không phân loại Kiến thức/Kỹ năng; kỹ năng là một concept đặt tên theo ý nghĩa.
- Khi nghĩa của concept thay đổi hẳn, tạo concept mới thay vì đổi tên concept cũ, để lịch sử mastery không bị gán sang kiến thức khác.

Invariant và validation nghiệp vụ nằm trong model (compact constructor, factory, method chuyển trạng thái); request DTO không dùng Bean Validation. Quy tắc cần dữ liệu khác (trùng tên giữa anh em) được unique index chặn và adapter dịch sang lỗi domain.

## Trạng thái concept và lịch sử thay đổi (TM-44)

`concept.id` giữ nguyên khi sửa, chuyển bài, ẩn và hiện lại. TM-44 không tạo bảng phiên bản hoặc bản chụp cây theo mỗi lần sửa: concept đang được tham chiếu cần giữ identity, còn lịch sử nhãn được lưu theo từng thao tác. Phát hành taxonomy có phiên bản thuộc TM-160; snapshot đề thuộc TM-58.

| Thao tác                                | Hành vi                                                                            |
| --------------------------------------- | ---------------------------------------------------------------------------------- |
| Tạo concept                             | Trạng thái `ACTIVE`                                                                |
| Ẩn / hiện lại                           | Chuyển `ACTIVE` ↔ `ARCHIVED`; lặp lại trạng thái đích là no-op, không ghi thêm log |
| PATCH concept đã ẩn                     | 409 `CURRICULUM_CONCEPT_ARCHIVED`, kể cả request rỗng hoặc không đổi bài           |
| Hiện lại khi trùng tên ACTIVE trong bài | 422 `CURRICULUM_NAME_DUPLICATE`, không phân biệt hoa/thường                        |
| Xóa concept                             | FK từ module khác có thể chặn; trạng thái ẩn không bỏ qua FK                       |
| Reorder / đọc tree                      | Vẫn bao gồm concept đã ẩn; client phải gửi đủ anh em khi reorder                   |
| Ghi khi môn đã lưu trữ                  | 409 `CURRICULUM_SUBJECT_ARCHIVED`                                                  |

Application service ghi `curriculum.change_log` sau khi lưu thành công, trong cùng transaction. Lỗi ghi log rollback cả thao tác. Chỉ ghi khi giá trị sau chuẩn hóa hoặc thứ tự ID thật sự đổi. `actor_id` lấy từ tenant hiện hành; các dòng của một thao tác dùng chung `Instant` từ `Clock`.

Sửa/ẩn/hiện/xóa concept dùng `PESSIMISTIC_WRITE` trước khi đọc trạng thái để xử lý nghiệp vụ. Reorder khóa các concept hiện có của bài theo ID cố định, rồi xử lý theo thứ tự hiển thị. Khóa được giữ tới cuối transaction, nên thao tác chờ sau archive đọc được trạng thái mới và không ghi đè concept về `ACTIVE` từ dữ liệu cũ. Các API đọc lịch sử/tree vẫn dùng query không khóa.

`SubjectService.update`, `archive` và `restore` cũng đọc môn bằng `PESSIMISTIC_WRITE`, lọc theo workspace. Update chờ sau archive bị từ chối với `CURRICULUM_SUBJECT_ARCHIVED`; archive chờ sau update giữ lại thông tin mới; archive đồng thời không ghi trùng log chuyển trạng thái.

Mọi thao tác sửa cây khóa theo thứ tự **môn → node**: `CurriculumAccess` khóa dòng môn trước khi đọc hoặc khóa Chương/Bài/Concept, kể cả khi request chỉ có ID của node (khóa môn qua subquery, không nạp node trước). Vì vậy các ghi trong một môn chạy tuần tự, không deadlock và không dùng node đọc từ trước khi chờ khóa; thao tác chờ sau archive môn nhận `CURRICULUM_SUBJECT_ARCHIVED`. Code mới sửa cây phải giữ thứ tự này.

Các action: `CREATED`, `RENAMED`, `DESCRIPTION_CHANGED`, `MOVED`, `REORDERED`, `ARCHIVED`, `RESTORED`, `DELETED`, `SUBJECT_UPDATED`. Một PATCH có thể sinh nhiều dòng tương ứng từng thay đổi. Reorder ghi một dòng trên container: môn khi sắp xếp chương, chương khi sắp xếp bài, bài khi sắp xếp concept. Log chụp tên node và tên cha cần thiết; không lưu nội dung mô tả cũ/mới.

### UI teacher

Trong cây môn, **Lịch sử thay đổi** mở lịch sử toàn môn; nút **Lịch sử** ở mỗi khái niệm mở lịch sử riêng. Người có quyền đọc vẫn xem được lịch sử của môn đã lưu trữ và khái niệm đã ẩn. Bộ lọc **Hiện cả kiến thức đã ẩn** mặc định tắt.

Panel chỉ tải khi mở, mỗi trang 20 dòng, mới nhất trước; nhóm ngày và giờ theo `Asia/Ho_Chi_Minh`. Câu mô tả dùng nhãn được chụp trong log, không dựng từ tên hiện tại. UI không tra cứu hay hiển thị email của người thao tác. Đóng panel hủy request; đổi workspace, tài khoản hoặc mục đang xem loại bỏ dữ liệu cũ và phản hồi đến muộn. Có trạng thái tải, rỗng, lỗi, hết phiên và thiếu quyền; lỗi tải cho thử lại.

## Database

Migration `V202610172200__create_curriculum_hierarchy.sql` tạo ba bảng. Mọi bảng có `workspace_id`; `topics` và `concepts` lưu thêm `subject_id` để đọc cả cây của một môn bằng hai query phẳng, không N+1.

| Ràng buộc                                                                  | Ý nghĩa                                                          |
| -------------------------------------------------------------------------- | ---------------------------------------------------------------- |
| `uq_subjects_workspace_name_grade_framework` (`lower`, chỉ `ACTIVE`)       | Không trùng môn trong workspace; môn đã lưu trữ cho dùng lại tên |
| `uq_topics_subject_chapter_name`, `uq_topics_parent_lesson_name` (`lower`) | Không trùng tên chương/bài cùng cấp, không phân biệt hoa/thường  |
| `uq_concepts_topic_name` (`lower`, chỉ `ACTIVE`)                           | Concept đã ẩn cho phép tạo concept ACTIVE cùng tên trong bài     |
| `ck_topics_kind_parent`                                                    | Chương không có cha, Bài phải có cha                             |
| `fk_topics_parent`, `fk_concepts_topic` (`ON DELETE NO ACTION`)            | Từ chối xóa mục còn con                                          |
| `workspace_id` (`ON DELETE CASCADE`), `created_by` (`ON DELETE RESTRICT`)  | Xóa workspace xóa cả cây; không xóa được tài khoản tác giả       |

Quan hệ cha → con dùng `NO ACTION` thay vì `RESTRICT`: `RESTRICT` kiểm tra ngay từng dòng nên làm hỏng việc xóa workspace dây chuyền qua cả cây, còn `NO ACTION` kiểm tra cuối câu lệnh.

TM-44 thêm migration `V202610300001__create_curriculum_change_log.sql` và `V202611020001__curriculum_concept_status.sql`, đều sau baseline develop `202610290005`. Migration trạng thái chưa merge được đổi timestamp từ `202610201000` để nâng cấp database develop mà không bật `outOfOrder`.

Database thử nghiệm đã áp dụng số cũ cần được xử lý riêng trước khi đổi migration; không tự sửa Flyway history hoặc bỏ qua validation trên database có dữ liệu cần giữ. Các kiểm thử nâng cấp dùng PostgreSQL tạm, không thao tác database của người dùng.

| Lưu trữ / ràng buộc                                       | Ý nghĩa                                                                                                           |
| --------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------- |
| `concepts.status`, `ck_concepts_status`                   | `ACTIVE` hoặc `ARCHIVED`, dữ liệu cũ mặc định `ACTIVE`                                                            |
| `change_log`                                              | UUID; workspace, môn, loại/ID node, action, nhãn trước/sau, cha trước/sau, actor và `occurred_at` (`TIMESTAMPTZ`) |
| FK workspace/môn `CASCADE`, actor `RESTRICT`              | Xóa môn/workspace xóa lịch sử; không xóa cứng được actor đang được tham chiếu                                     |
| `node_id`, `parent_before`, `parent_after` không có FK    | Giữ được lịch sử sau khi node/cha bị xóa                                                                          |
| Trigger `change_log_append_only`                          | Từ chối `UPDATE`; `DELETE` được giữ để phục vụ cascade                                                            |
| `idx_change_log_subject_time`, `idx_change_log_node_time` | Query có workspace và môn/node, sắp `occurred_at DESC, id DESC`                                                   |

Thứ tự hiển thị là `sort_order` sắp theo `(sort_order, id)`. Mục mới xếp sau mục cuối (`max + 1`); sắp xếp lại phải gửi đủ và đúng tập anh em, server gán lại `0..n-1`.
Server kiểm tra cấp của nút cha trước khi đọc danh sách cùng cấp, nên cha sai cấp trả `CURRICULUM_INVALID_PARENT` ngay cả khi danh sách gửi lên rỗng.

## API

Prefix `${teachmate.api.prefix}/curriculum`, header `X-Tenant-Id`. Đọc cần `CONTENT_READ`, ghi cần `CONTENT_AUTHOR`; quyền được kiểm ở `@PreAuthorize` và kiểm lại trong application service trước mọi tra cứu. Contract chi tiết ở `contracts/openapi/openapi-skeleton.yaml`.

| Nhóm            | Endpoint                                                                                                   |
| --------------- | ---------------------------------------------------------------------------------------------------------- |
| Môn             | `GET/POST /subjects`, `GET/PATCH /subjects/{id}`, `POST /subjects/{id}/archive`, `GET /subjects/{id}/tree` |
| Chương/Bài      | `POST /subjects/{id}/topics`, `PUT /subjects/{id}/topics/order`, `PATCH/DELETE /topics/{id}`               |
| Concept         | `POST /topics/{lessonId}/concepts`, `PUT /topics/{lessonId}/concepts/order`, `PATCH/DELETE /concepts/{id}` |
| Ẩn/hiện concept | `POST /concepts/{id}/archive`, `POST /concepts/{id}/restore`                                               |
| Lịch sử         | `GET /subjects/{id}/changes`, `GET /concepts/{id}/changes`                                                 |

Khôi phục môn (TM-184) yêu cầu `CONTENT_AUTHOR`: `POST /subjects/{id}/restore` chuyển `ARCHIVED` → `ACTIVE`, trả 200 cùng môn học và ghi lịch sử `RESTORED` trong cùng transaction. Môn đang dùng trả 409 `CURRICULUM_SUBJECT_ACTIVE`; trùng môn đang dùng theo tên, khối và bộ chương trình trả 422 `CURRICULUM_NAME_DUPLICATE` tại `/name` nhờ unique index hiện có. Khôi phục không đổi trạng thái các concept đã ẩn. Teacher-web có nút **Khôi phục**, xác nhận, trạng thái đang xử lý và lỗi tiếng Việt; danh sách được tải lại theo bộ lọc hiện tại.

Môn đã lưu trữ chỉ đọc: mọi thay đổi cây trả `409 CURRICULUM_SUBJECT_ARCHIVED`. Tài nguyên của workspace khác trả `404 CURRICULUM_NOT_FOUND`.

Hai API lịch sử dùng `page >= 0`, `size` từ 1–100; mặc định `page=0&size=20`. Response page gồm `items`, `page`, `size`, `totalItems`, `totalPages`, `hasNext`. Mỗi item gồm `id`, `nodeType`, `nodeId`, `action`, `nameBefore`, `nameAfter`, `parentBefore`, `parentAfter`, `parentNameBefore`, `parentNameAfter`, `actorId`, `occurredAt`; không trả email, workspace ID hoặc subject ID trong item.

Concept đã ẩn và môn đã lưu trữ vẫn đọc được lịch sử. Concept đã xóa trả 404 ở API concept; các dòng của nó vẫn đọc được qua API lịch sử môn. Lịch sử môn bao gồm thay đổi của cả môn và các node bên trong. Trang vượt cuối trả danh sách rỗng cùng metadata phân trang.

| Mã lỗi                                                                                             | HTTP | Khi nào                                                   |
| -------------------------------------------------------------------------------------------------- | ---- | --------------------------------------------------------- |
| `CURRICULUM_NAME_INVALID`, `…_GRADE_LEVEL_INVALID`, `…_FRAMEWORK_INVALID`, `…_DESCRIPTION_INVALID` | 422  | Text rỗng hoặc quá dài                                    |
| `CURRICULUM_NAME_DUPLICATE`                                                                        | 422  | Trùng tên trong cùng cấp                                  |
| `CURRICULUM_INVALID_PARENT`                                                                        | 422  | Sai cấp hoặc chuyển sang môn khác                         |
| `CURRICULUM_ORDER_INVALID`                                                                         | 422  | Danh sách sắp xếp thiếu, thừa hoặc lặp                    |
| `CURRICULUM_SUBJECT_ARCHIVED`                                                                      | 409  | Sửa cây của môn đã lưu trữ                                |
| `CURRICULUM_HAS_CHILDREN`                                                                          | 409  | Xóa Chương còn Bài hoặc Bài còn Concept                   |
| `CURRICULUM_CONCEPT_IN_USE`                                                                        | 409  | Xóa concept đang được tham chiếu                          |
| `CURRICULUM_CONCEPT_ARCHIVED`                                                                      | 409  | PATCH concept đã ẩn                                       |
| `CURRICULUM_PAGE_INVALID`                                                                          | 422  | Page âm hoặc size ngoài 1–100, field `/page` hoặc `/size` |

## Taxonomy nền tảng (TM-160)

Một bộ chương trình chuẩn dùng chung cho mọi workspace, không chép vào từng workspace. Bản nháp là cây curriculum bình thường trong workspace `PLATFORM` cố định `00000000-0000-4000-8000-000000000001`; admin soạn bằng các API `/curriculum/...` ở trên với `X-Tenant-Id` là workspace này. Giáo viên chỉ đọc phiên bản đã phát hành mới nhất, không ghim phiên bản; muốn thêm nội dung riêng thì tạo môn trong workspace của mình.

| Thành phần | Quy tắc |
| --- | --- |
| `curriculum.taxonomy_releases` | `version` tăng dần, duy nhất; ghi chú 1–500 ký tự sau trim, người và thời điểm phát hành |
| `curriculum.taxonomy_release_nodes` | Bản chụp toàn bộ node của môn `ACTIVE` (gồm concept `ARCHIVED`), `parent_id` giữ như bản nháp; không FK tới bảng nháp để sống qua việc xóa node |
| `curriculum.taxonomy_release_prerequisites` | Bản chụp cạnh tiên quyết cùng môn của môn `ACTIVE`. Hai đầu liên kết tới node trong cùng bản phát hành. Bản phát hành từ trước TM-204 có danh sách cạnh rỗng vì lúc đó chưa lưu cạnh |
| Bất biến | Trigger từ chối cả `UPDATE` và `DELETE` trên ba bảng phiên bản |
| Phát hành | Kiểm quyền và ghi chú → advisory lock `taxonomy-publish` → khóa đồ thị workspace → khóa mọi môn nền tảng theo id (thứ tự môn → node) → so `expectedVersion` → lấy node và cạnh nháp → diff → ghi phiên bản, node và cạnh trong một transaction. Thay đổi riêng cạnh vẫn phát hành được |
| Quyền phát hành | Phải đồng thời ở workspace nền tảng **và** có `CONTENT_PUBLISH`; `CONTENT_PUBLISH` ở workspace khác bị 403 |
| Đọc của giáo viên | `CONTENT_READ` trong workspace của mình. API chỉ đọc bảng phiên bản, bỏ concept `ARCHIVED` và cạnh có đầu mút bị ẩn |

`POST /platform/releases` không dùng `Idempotency-Key`: `expectedVersion` là compare-and-set nên gửi lại sau khi thành công nhận `409 CURRICULUM_TAXONOMY_RELEASE_STALE`, không tạo phiên bản trùng. UI admin coi trường hợp phiên bản mới nhất do chính mình phát hành với đúng ghi chú là thành công.

| Endpoint (`/curriculum/platform`) | Quyền | Ghi chú |
| --- | --- | --- |
| `GET /subjects`, `GET /subjects/{id}/tree` | `CONTENT_READ` | Phiên bản mới nhất; rỗng hoặc 404 trước lần phát hành đầu |
| `GET /draft/changes` | Publisher | `baseVersion` và thay đổi `ADDED`, `RENAMED`, `DESCRIPTION_CHANGED`, `MOVED`, `REORDERED`, `HIDDEN`, `RESTORED`, `REMOVED`, `PREREQUISITE_ADDED`, `PREREQUISITE_REMOVED`, sắp theo tên môn, cấp, tên |
| `GET /releases?page&size` | Publisher | Mới nhất trước |
| `POST /releases` | Publisher | `{note, expectedVersion}`; 422 `CURRICULUM_TAXONOMY_NOTE_INVALID` / `…_EXPECTED_VERSION_INVALID`, 409 `…_NO_CHANGES` / `…_RELEASE_STALE` |

### Seed

`TaxonomySeedRunner` nạp `resources/taxonomy/gdpt-2018/*.json` (Toán 12, Sinh 12 theo GDPT 2018) **vào bản nháp** khi `teachmate.curriculum.taxonomy-seed.enabled=true` (mặc định `false`; bật trong `application-local.example.yaml`). Mỗi file một transaction dưới advisory lock `taxonomy-seed`, khóa môn trước khi ghi node. `key` trong file là định danh vĩnh viễn, ghi vào `curriculum.taxonomy_seed_entries` cùng nguồn, tác giả và `seedVersion`:

- Key đã có: bỏ qua, không ghi đè và không tạo lại mục admin đã sửa hoặc xóa.
- Key mới trùng tên anh em (không phân biệt hoa thường, kể cả concept đã ẩn, ưu tiên `ACTIVE`): nhận node đó.
- Cha không còn hoặc môn đã lưu trữ: bỏ nhánh con, log WARN.
- Node mới xếp sau anh em hiện có; lịch sử ghi với tài khoản hệ thống `…0002`.

Seed không phát hành. Giáo viên chỉ thấy nội dung sau khi admin phát hành; concept Sinh 12 là bản nháp cần giáo viên Sinh rà trước lần phát hành đầu.

### UI

- **admin-web `/curriculum`**: ba bước *Soạn nội dung → Kiểm tra thay đổi → Phát hành*. Soạn: chọn/thêm môn, thêm, đổi tên tại chỗ (Enter/Esc), lên/xuống, ẩn/hiện, xóa có xác nhận. Kiểm tra: tóm tắt và câu tiếng Việt nhóm theo môn, gồm các quan hệ tiên quyết thêm hoặc bỏ. Phát hành: ghi chú bắt buộc và hộp xác nhận. Có lịch sử phát hành. Tài khoản thiếu workspace nền tảng thấy hướng dẫn xin quyền.
- **teacher-web**: tab *Chương trình chuẩn* chỉ đọc cạnh *Chương trình của tôi*; chọn môn, cây gập mở, “Phiên bản N”, tìm bài/khái niệm không phân biệt dấu. Mở *Tiên quyết* để xem *Cần học trước* và *Mở khóa* của khái niệm trong bản phát hành đang xem.

## Quan hệ tiên quyết (TM-43)

Cạnh "A là tiên quyết của B" trong cùng workspace lưu ở `curriculum.concept_prerequisites` (`prerequisite_id` = A, `concept_id` = B). Cạnh tiên quyết không có trọng số.

- **Cùng workspace, khác môn được (TM-203):** A và B có thể thuộc hai môn bất kỳ đang `ACTIVE` trong cùng workspace, kể cả bản nháp nền tảng; không hạn chế khối hay khung chương trình. FK phía B `(concept_id, workspace_id, subject_id)` và phía A `(prerequisite_id, workspace_id, prerequisite_subject_id)` cùng tham chiếu `concepts(id, workspace_id, subject_id)`. DB chặn sai môn ở mỗi phía và khác workspace. Concept không chuyển môn được.
- **Tiên quyết từ chương trình chuẩn (TM-205):** Cạnh từ concept chuẩn P đến concept B của giáo viên lưu ở `curriculum.concept_platform_prerequisites`. POST mặc định dùng `source=WORKSPACE`; với `source=PLATFORM` chỉ chọn được P đang `ACTIVE` trong bản phát hành mới nhất. Tra cứu chỉ dùng bản chụp phát hành. UUID chưa từng phát hành và UUID không tồn tại cùng trả `404 CURRICULUM_NOT_FOUND`. Concept đã phát hành bị ẩn hoặc vắng ở bản mới nhất trả `409 CURRICULUM_PREREQUISITE_CONCEPT_ARCHIVED`. Nguồn lạ hoặc yêu cầu `PLATFORM` trong workspace nền tảng trả `422 CURRICULUM_PREREQUISITE_SOURCE_INVALID`. Hai nguồn dùng chung hạn mức 20 cạnh trực tiếp. Concept chuẩn không phụ thuộc concept của giáo viên nên các cạnh này không thể tạo chu trình.
  - Cạnh hiện hữu giữ nguyên khi P bị ẩn hoặc vắng ở bản mới nhất. GET trả `source=PLATFORM`, các nhãn từ bản phát hành gần nhất chứa P và trạng thái `ARCHIVED` nếu P không còn hoạt động ở bản mới nhất; `subjectStatus` phản ánh môn còn xuất hiện ở bản mới nhất hay không. Giáo viên vẫn gỡ cạnh theo ID khi môn B còn hoạt động. Lịch sử thêm/gỡ giữ ID và tên đã phát hành tại thời điểm ghi.
  - Chain `UPSTREAM` trả P như nút lá ở độ sâu bằng độ sâu của B cộng 1 nếu còn trong giới hạn yêu cầu, lấy độ sâu nhỏ nhất khi có nhiều đường. Truy vấn dừng tại P và không duyệt đồ thị phát hành. `DOWNSTREAM` chỉ duyệt các cạnh trong workspace.
  - FK `NO ACTION` chặn xóa cứng cả P trong bản nháp nền tảng và B khi cạnh còn tồn tại (`409 CURRICULUM_CONCEPT_IN_USE`). Khi P đã bị xóa trước lúc ghi cạnh, FK chặn thao tác và API trả `409 CURRICULUM_PREREQUISITE_CONCEPT_ARCHIVED`. Thêm cạnh dùng bản phát hành mới nhất tại thời điểm kiểm tra, nên một bản phát hành đồng thời có thể ẩn P ngay sau đó. Cạnh vừa thêm vẫn được giữ.
- **Từ chối kèm lý do:** tự trỏ, thiếu `prerequisiteId` (422); chu trình xuyên môn ở mọi độ dài, trùng, vượt 20 tiên quyết trực tiếp, A hoặc B đã ẩn (409); concept khác workspace (404). Môn của B đã lưu trữ trả `CURRICULUM_SUBJECT_ARCHIVED`; môn của A đã lưu trữ trả `CURRICULUM_PREREQUISITE_SUBJECT_ARCHIVED` (409). Không còn mã `PREREQUISITE_OTHER_SUBJECT`.
- **Đồng thời:** mọi thao tác thêm/gỡ cạnh lấy `pg_advisory_xact_lock(hashtextextended(workspace, 203))` trước khi khóa môn B. Khi thêm cạnh cùng workspace, service khóa cả môn A trước khi đọc concept A để thấy trạng thái mới nhất sau khi chờ khóa. Khi thêm cạnh từ chương trình chuẩn hoặc gỡ cạnh, service chỉ khóa môn B. Các writer đồ thị được tuần tự hóa theo workspace. Phát hành taxonomy cũng lấy khóa đồ thị trước khi khóa các môn. Các thao tác ghi cây còn lại chỉ khóa một môn. Khóa workspace giảm thông lượng ghi cạnh đồng thời.
- **Truy vấn:** recursive CTE chỉ lọc theo workspace, duyệt xuyên môn. Kiểm tra chu trình dùng `UNION`, truy vấn chuỗi có trần độ sâu 10 và lấy độ sâu ngắn nhất cho từng concept, nên luôn dừng kể cả khi dữ liệu có chu trình.
- **Ẩn và xóa:** concept hoặc môn bị ẩn sau khi đã nối vẫn giữ cạnh và luôn được trả trong danh sách trực tiếp/chuỗi. Mỗi `ConceptLink` mang `subjectId`, `subjectName`, `subjectGradeLevel` (string), `subjectStatus` (`ACTIVE`/`ARCHIVED`) của chính concept đó để UI hiển thị nhãn môn và “đã lưu trữ”. Vẫn gỡ cạnh được khi môn A đã lưu trữ, miễn môn B còn `ACTIVE`. Concept có cạnh xuyên môn cũng không xóa được (FK `NO ACTION` → `CURRICULUM_CONCEPT_IN_USE`).
- **Lịch sử:** mỗi lần thêm/xóa ghi `PREREQUISITE_ADDED` / `PREREQUISITE_REMOVED` trên concept B, `related_node_id` / `related_name` giữ id và tên A.
- **API** (`/api/v1/curriculum`): `GET /concepts/{id}/prerequisites` (trực tiếp hai chiều), `GET /concepts/{id}/prerequisite-chain?direction=UPSTREAM|DOWNSTREAM&depth=1..10` (`CONTENT_READ`); `POST /concepts/{id}/prerequisites`, `DELETE /concepts/{id}/prerequisites/{prerequisiteId}` (`CONTENT_AUTHOR`, trả 204).
- **UI:** nút *Tiên quyết* trên dòng concept ở teacher-web (cây môn) và admin-web (bản nháp taxonomy). Panel *Cần học trước* / *Mở khóa*, picker nhóm theo bài, bấm tên để chuyển concept.
- **Bản nháp nền tảng:** bản phát hành lưu cạnh cùng môn. Cạnh khác môn được chỉnh sửa trong bản nháp.
- **Handoff UI TM-203:** teacher-web dùng `GET /subjects?status=ACTIVE`, bỏ môn hiện tại, sắp `gradeLevel` tăng dần rồi tên theo locale `vi` không phân biệt hoa thường; tải `GET /subjects/{id}/tree` để chọn concept. Không cần endpoint mới. Admin-web chỉ hiện nhãn môn khác, không thêm picker; nếu DraftOutline không điều hướng xuyên môn thì vô hiệu hóa với title “Thuộc môn khác”. Dialog của concept thuộc môn đã lưu trữ chỉ cho xem.

## Quy ước cho module dùng curriculum

- `questionbank.question_concept_mappings` tham chiếu `concept_id` tới `curriculum.concepts(id)` bằng FK `NO ACTION`, không `CASCADE`. Concept đang được tham chiếu không xóa được: adapter dịch vi phạm FK thành `CURRICULUM_CONCEPT_IN_USE` (`CONCEPT_IN_USE`); chỉ có thể ẩn concept thay cho xóa.
- Module dùng public port `ConceptReferenceUseCase`, cần quyền `CONTENT_READ` hiện hành và tối đa 100 ID khác nhau mỗi lần gọi; không đọc bảng nội bộ curriculum.
- `selectable` bắt buộc chạy trong transaction của caller (`MANDATORY`), giữ khóa `FOR SHARE` trên concept workspace tới khi lưu mapping. Nguồn chọn được là concept workspace `ACTIVE` thuộc môn `ACTIVE`, hoặc concept `ACTIVE` trong bản phát hành nền tảng mới nhất. Tham chiếu cũ vẫn giữ khi concept bị ẩn, nhưng không gắn mới được.
- `labels` trả nhãn concept nhìn thấy được, kể cả concept không còn chọn được. Nhãn nền tảng lấy từ bản phát hành mới nhất có chứa node đó, không lấy từ bản nháp; ID lạ hoặc khác workspace bị bỏ qua.
- Snapshot cần giữ nghĩa lịch sử phải chép `conceptId`, dấu concept chính, tên concept và đường dẫn Chương › Bài tại thời điểm chụp; không dựng lại nhãn lịch sử từ cây hiện tại.
- TM-45 đã triển khai mapping câu hỏi trong `questionbank.question_concept_mappings`; migration chuyển tag khớp duy nhất thành mapping, tag còn lại giữ trong `questionbank.question_concepts`. Mapping không phụ thuộc bảng phiên bản của TM-44. TM-43 / TM-203 tiếp nhận cạnh tiên quyết giữa concept cùng workspace, kể cả khác môn, không tự trỏ và không có chu trình; invariant chu trình thuộc đồ thị của workspace.
- TM-160 cung cấp taxonomy nền tảng có phiên bản (mục bên dưới); TM-58 tiếp nhận snapshot nhãn concept khi publish đề.
- TM-161 đọc cây môn workspace đang hoạt động hoặc cây nền tảng đã phát hành để tạo hàng đợi gợi ý. Duyệt ghi nguồn, độ tin cậy, phiên bản và người duyệt. Xác nhận hàng loạt chỉ nhận gợi ý đạt ngưỡng cho câu chưa khóa. Gợi ý dưới ngưỡng cần giáo viên duyệt từng câu. Xem [Duyệt gợi ý concept](question-metadata.md#duyệt-gợi-ý-concept-tm-161).

## Giới hạn hiện tại

- Tài khoản có `CONTENT_AUTHOR` nhưng thiếu `CONTENT_READ` nhận 403 khi lưu mapping; quyền tác giả không thay thế quyền đọc mà `ConceptReferenceUseCase` yêu cầu.
- TM-180 thực thi `Idempotency-Key` cho tạo subject/topic/concept: receipt theo workspace, actor, operation (gồm ID cha), key; cùng JSON body trả lại envelope 201 đã lưu trong 24 giờ, khác body trả `409 IDEMPOTENCY_KEY_REUSED`. Hết TTL cùng key là request mới. Membership/permission hiện hành vẫn được kiểm tra. Các thao tác mapping, archive/restore và prerequisite không thuộc cơ chế receipt create này.
