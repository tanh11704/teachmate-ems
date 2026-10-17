package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumException;
import java.util.UUID;

public record CurriculumItem(
    UUID id,
    UUID curriculumId,
    UUID parentId,
    CurriculumItemType type,
    String code,
    String name,
    int position,
    UUID sourceItemId) {
  public CurriculumItem {
    id = CurriculumFields.id(id, "ID chương/bài học");
    curriculumId = CurriculumFields.id(curriculumId, "ID khung chương trình");
    if (type == null || position < 1) {
      throw new InvalidCurriculumException("Loại chương/bài học phải hợp lệ và thứ tự phải dương.");
    }
    if (type == CurriculumItemType.CHAPTER && parentId != null) {
      throw new InvalidCurriculumException("Chương không được có mục cha.");
    }
    if (type == CurriculumItemType.LESSON && parentId == null) {
      throw new InvalidCurriculumException("Bài học phải có chương cha.");
    }
    if (id.equals(parentId) || id.equals(sourceItemId)) {
      throw new InvalidCurriculumException(
          "Mục không được tham chiếu chính nó làm cha hoặc nguồn.");
    }
    code = CurriculumFields.text(code, "Mã chương/bài học");
    name = CurriculumFields.text(name, "Tên chương/bài học");
  }
}
