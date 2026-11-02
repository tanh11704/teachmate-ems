# Curriculum knowledge graph

EP05 (TM-5) gắn câu hỏi và đề thi với khung chương trình để phân tích học sinh hổng kiến thức ở đâu. TM-42 xây cây chương trình; TM-44 bổ sung ẩn concept và nhật ký thay đổi. Tài liệu này mô tả backend và quy ước cho các module sử dụng curriculum.

## Phạm vi theo story

| Story  | Nội dung                                                               | Trạng thái thiết kế                              |
| ------ | ---------------------------------------------------------------------- | ------------------------------------------------ |
| TM-42  | Cây Môn → Chương → Bài → Concept: tạo, sửa, sắp xếp, xóa, tìm theo môn | Đã triển khai backend                            |
| TM-44  | Ẩn/hiện concept, nhật ký thay đổi chương trình                         | Đã có backend và UI teacher; chờ nghiệm thu      |
| TM-43  | Quan hệ tiên quyết giữa concept, không chu trình                       | Chốt bảng; model chọn khi làm story              |
| TM-160 | Taxonomy nền tảng, seed và phát hành có phiên bản                      | Phạm vi mở rộng, chưa triển khai                 |
| TM-45  | Gắn câu hỏi với concept có ID ổn định                                  | Chốt ràng buộc FK                                |
| TM-58  | Publish đề và snapshot nhãn concept                                    | Thuộc assessment, ngoài TM-44                    |
| TM-161 | Duyệt hàng loạt gợi ý concept do AI đề xuất                            | Chốt hướng mở rộng                               |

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

`SubjectService.update` và `archive` cũng đọc môn bằng `PESSIMISTIC_WRITE`, lọc theo workspace. Update chờ sau archive bị từ chối với `CURRICULUM_SUBJECT_ARCHIVED`; archive chờ sau update giữ lại thông tin mới; archive đồng thời không ghi trùng log chuyển trạng thái.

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

## API

Prefix `${teachmate.api.prefix}/curriculum`, header `X-Tenant-Id`. Đọc cần `CONTENT_READ`, ghi cần `CONTENT_AUTHOR`; quyền được kiểm ở `@PreAuthorize` và kiểm lại trong application service trước mọi tra cứu. Contract chi tiết ở `contracts/openapi/openapi-skeleton.yaml`.

| Nhóm            | Endpoint                                                                                                   |
| --------------- | ---------------------------------------------------------------------------------------------------------- |
| Môn             | `GET/POST /subjects`, `GET/PATCH /subjects/{id}`, `POST /subjects/{id}/archive`, `GET /subjects/{id}/tree` |
| Chương/Bài      | `POST /subjects/{id}/topics`, `PUT /subjects/{id}/topics/order`, `PATCH/DELETE /topics/{id}`               |
| Concept         | `POST /topics/{lessonId}/concepts`, `PUT /topics/{lessonId}/concepts/order`, `PATCH/DELETE /concepts/{id}` |
| Ẩn/hiện concept | `POST /concepts/{id}/archive`, `POST /concepts/{id}/restore`                                               |
| Lịch sử         | `GET /subjects/{id}/changes`, `GET /concepts/{id}/changes`                                                 |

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

## Quy ước cho module dùng curriculum

- Tham chiếu `concept_id` tới `curriculum.concepts(id)` bằng FK `RESTRICT`/`NO ACTION`, không `CASCADE`. Adapter dịch vi phạm FK khi xóa thành `CURRICULUM_CONCEPT_IN_USE`; người dùng có thể ẩn concept thay cho xóa.
- Luồng tạo mapping mới chỉ cho chọn concept `ACTIVE`. Tham chiếu cũ vẫn giữ nguyên khi concept bị ẩn; module sử dụng phải kiểm tra điều kiện chọn qua public port phù hợp.
- Snapshot cần giữ nghĩa lịch sử phải chép `conceptId`, dấu concept chính, tên concept và đường dẫn Chương › Bài tại thời điểm chụp; không dựng lại nhãn lịch sử từ cây hiện tại.
- TM-45 tiếp nhận mapping câu hỏi với ID concept ổn định và migration tag tự do trong `questionbank.question_concepts`; mapping không phụ thuộc bảng phiên bản của TM-44. TM-43 tiếp nhận cạnh tiên quyết giữa concept cùng môn, không tự trỏ và không có chu trình; invariant chu trình thuộc đồ thị của môn.
- TM-160 tiếp nhận seed và phát hành taxonomy nền tảng có phiên bản; TM-58 tiếp nhận snapshot nhãn concept khi publish đề. Các cơ chế này chưa được triển khai trong TM-44.
- TM-161 bổ sung nguồn, độ tin cậy, phiên bản model và người duyệt cho gợi ý mapping; gợi ý độ tin cậy thấp không tự xác nhận.

## Giới hạn hiện tại

- `Idempotency-Key` mới được khai báo trong contract như các endpoint khác của repo; server chưa xử lý.
