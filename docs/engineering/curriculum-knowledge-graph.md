# Curriculum knowledge graph

EP05 (TM-5) gắn câu hỏi và đề thi với khung chương trình có phiên bản, để phân tích được học sinh hổng kiến thức ở đâu. Tài liệu này ghi thiết kế chung của Epic đã thống nhất khi làm TM-42, cùng các ràng buộc mà story sau phải giữ.

## Phạm vi theo story

| Story  | Nội dung                                                            | Trạng thái thiết kế                         |
| ------ | ------------------------------------------------------------------- | ------------------------------------------- |
| TM-42  | Cây Môn → Chương → Bài → Concept: tạo, sửa, sắp xếp, xóa, tìm theo môn | Đã triển khai backend                       |
| TM-44  | Phát hành phiên bản, so sánh thay đổi, phiên bản bất biến           | Chốt ràng buộc; cách lưu chọn khi làm story |
| TM-43  | Quan hệ tiên quyết giữa concept, không chu trình                    | Chốt bảng; model chọn khi làm story         |
| TM-160 | Taxonomy chuẩn của nền tảng, seed idempotent                        | Chốt hướng mở rộng                          |
| TM-45  | Gắn câu hỏi với concept theo phiên bản                              | Chốt ràng buộc FK                           |
| TM-161 | Duyệt hàng loạt gợi ý concept do AI đề xuất                         | Chốt hướng mở rộng                          |

## Mô hình

Bounded context `curriculum` sở hữu môn, chương, bài, concept, quan hệ tiên quyết và phiên bản. Mapping câu hỏi ↔ concept thuộc `questionbank`; snapshot đề thuộc `assessment`. Context khác chỉ dùng public port hoặc event, không đọc bảng `curriculum`.

Cây có **bốn cấp cố định**:

| Cấp         | Domain                     | Bảng                  | Quy tắc                                           |
| ----------- | -------------------------- | --------------------- | ------------------------------------------------- |
| Môn         | `Subject`                  | `curriculum.subjects` | Gốc của cây; tên, khối, bộ chương trình tùy chọn  |
| Chương      | `Topic` (`kind = CHAPTER`) | `curriculum.topics`   | Không có cha                                      |
| Bài học     | `Topic` (`kind = LESSON`)  | `curriculum.topics`   | Cha là một Chương cùng môn                        |
| Concept     | `Concept`                  | `curriculum.concepts` | Thuộc một Bài cùng môn; câu hỏi và AI dùng cấp này |

- "Chương trình" trong Jira (vd. GDPT 2018) là cột `subjects.framework`, không phải một cấp riêng.
- Chương và Bài dùng chung bảng `topics` vì có cùng hành vi (đổi tên, sắp xếp, xóa). Concept tách bảng riêng vì chỉ concept được câu hỏi, cạnh tiên quyết và gợi ý AI tham chiếu; FK tới `concepts` tự bảo đảm đúng cấp.
- Độ sâu cố định nên cây **không thể có chu trình**: Chương không có cha, cha của Bài phải là Chương, Concept chỉ thuộc Bài. Chu trình tiên quyết là bài toán riêng của TM-43.
- Concept không phân loại Kiến thức/Kỹ năng; kỹ năng là một concept đặt tên theo ý nghĩa.
- Khi nghĩa của concept thay đổi hẳn, tạo concept mới thay vì đổi tên concept cũ, để lịch sử mastery không bị gán sang kiến thức khác.

Invariant và validation nghiệp vụ nằm trong model (compact constructor, factory, method chuyển trạng thái); request DTO không dùng Bean Validation. Quy tắc cần dữ liệu khác (trùng tên giữa anh em) được unique index chặn và adapter dịch sang lỗi domain.

## Database

Migration `V202610172200__create_curriculum_hierarchy.sql` tạo ba bảng. Mọi bảng có `workspace_id`; `topics` và `concepts` lưu thêm `subject_id` để đọc cả cây của một môn bằng hai query phẳng, không N+1.

| Ràng buộc                                                             | Ý nghĩa                                                       |
| --------------------------------------------------------------------- | ------------------------------------------------------------- |
| `uq_subjects_workspace_name_grade_framework` (`lower`, chỉ `ACTIVE`)  | Không trùng môn trong workspace; môn đã lưu trữ cho dùng lại tên |
| `uq_topics_subject_chapter_name`, `uq_topics_parent_lesson_name`, `uq_concepts_topic_name` (`lower`) | Không trùng tên giữa các mục cùng cấp, không phân biệt hoa/thường |
| `ck_topics_kind_parent`                                               | Chương không có cha, Bài phải có cha                          |
| `fk_topics_parent`, `fk_concepts_topic` (`ON DELETE NO ACTION`)       | Từ chối xóa mục còn con                                       |
| `workspace_id` (`ON DELETE CASCADE`), `created_by` (`ON DELETE RESTRICT`) | Xóa workspace xóa cả cây; không xóa được tài khoản tác giả     |

Quan hệ cha → con dùng `NO ACTION` thay vì `RESTRICT`: `RESTRICT` kiểm tra ngay từng dòng nên làm hỏng việc xóa workspace dây chuyền qua cả cây, còn `NO ACTION` kiểm tra cuối câu lệnh.

Thứ tự hiển thị là `sort_order` sắp theo `(sort_order, id)`. Mục mới xếp sau mục cuối (`max + 1`); sắp xếp lại phải gửi đủ và đúng tập anh em, server gán lại `0..n-1`.

## API

Prefix `${teachmate.api.prefix}/curriculum`, header `X-Tenant-Id`. Đọc cần `CONTENT_READ`, ghi cần `CONTENT_AUTHOR`; quyền được kiểm ở `@PreAuthorize` và kiểm lại trong application service trước mọi tra cứu. Contract chi tiết ở `contracts/openapi/openapi-skeleton.yaml`.

| Nhóm   | Endpoint                                                                                                        |
| ------ | --------------------------------------------------------------------------------------------------------------- |
| Môn    | `GET/POST /subjects`, `GET/PATCH /subjects/{id}`, `POST /subjects/{id}/archive`, `GET /subjects/{id}/tree`      |
| Chương/Bài | `POST /subjects/{id}/topics`, `PUT /subjects/{id}/topics/order`, `PATCH/DELETE /topics/{id}`                |
| Concept | `POST /topics/{lessonId}/concepts`, `PUT /topics/{lessonId}/concepts/order`, `PATCH/DELETE /concepts/{id}`     |

Môn đã lưu trữ chỉ đọc: mọi thay đổi cây trả `409 CURRICULUM_SUBJECT_ARCHIVED`. Tài nguyên của workspace khác trả `404 CURRICULUM_NOT_FOUND`.

| Mã lỗi                                             | HTTP | Khi nào                                     |
| -------------------------------------------------- | ---- | ------------------------------------------- |
| `CURRICULUM_NAME_INVALID`, `…_GRADE_LEVEL_INVALID`, `…_FRAMEWORK_INVALID`, `…_DESCRIPTION_INVALID` | 422  | Text rỗng hoặc quá dài                      |
| `CURRICULUM_NAME_DUPLICATE`                        | 422  | Trùng tên trong cùng cấp                    |
| `CURRICULUM_INVALID_PARENT`                        | 422  | Sai cấp hoặc chuyển sang môn khác           |
| `CURRICULUM_ORDER_INVALID`                         | 422  | Danh sách sắp xếp thiếu, thừa hoặc lặp      |
| `CURRICULUM_SUBJECT_ARCHIVED`                      | 409  | Sửa cây của môn đã lưu trữ                  |
| `CURRICULUM_HAS_CHILDREN`                          | 409  | Xóa Chương còn Bài hoặc Bài còn Concept     |
| `CURRICULUM_CONCEPT_IN_USE`                        | 409  | Xóa concept đang được tham chiếu            |

## Ràng buộc cho story sau

- **TM-45:** bảng mapping câu hỏi ↔ concept khai báo FK tới `curriculum.concepts(id)` với `ON DELETE RESTRICT` hoặc `NO ACTION`, **không dùng `CASCADE`**. `JpaConceptStore` dịch mọi vi phạm khóa ngoại khi xóa concept thành `CURRICULUM_CONCEPT_IN_USE`, nên AC3 của TM-42 tự có hiệu lực khi FK xuất hiện. Mapping lưu cặp `(concept_id, phiên bản)` và cần migrate tag tự do hiện có trong `questionbank.question_concepts`.
- **TM-44:** `id` của concept **giữ nguyên qua mọi phiên bản**; không có `concept_key` riêng. Phiên bản là bản chụp bất biến tham chiếu các `id` đó, chỉ tạo khi phát hành chứ không tạo theo từng lần sửa. Concept đã nằm trong một phiên bản phát hành thì chỉ được lưu trữ, không xóa.
- **TM-43:** cạnh tiên quyết nối hai concept cùng môn, không trỏ chính nó, không tạo chu trình; quy tắc không chu trình thuộc về đồ thị của môn, không thuộc từng cạnh.
- **TM-160:** khung của nền tảng có `workspace_id` NULL và chỉ đọc với giáo viên; thêm cột `code` nullable, unique trong môn, để seed chạy lại không nhân bản. Giáo viên tùy chỉnh bằng cách sao chép môn vào workspace của mình.
- **TM-161:** thêm nguồn, độ tin cậy, phiên bản model và người duyệt vào bảng mapping của TM-45; gợi ý độ tin cậy thấp không bao giờ tự xác nhận.

## Giới hạn hiện tại

- Chưa khóa ghi khi sửa Môn: `update` và `archive` đồng thời có thể làm môn đã lưu trữ trở lại `ACTIVE`. Hướng xử lý là đọc với `PESSIMISTIC_WRITE` như `JpaQuestionRepository.findForUpdate`.
- `Idempotency-Key` mới được khai báo trong contract như các endpoint khác của repo; server chưa xử lý.
- Hai request tạo mục cùng lúc có thể nhận cùng `sort_order`; thứ tự vẫn ổn định nhờ `id` và lần sắp xếp kế tiếp sẽ chuẩn hóa lại.
