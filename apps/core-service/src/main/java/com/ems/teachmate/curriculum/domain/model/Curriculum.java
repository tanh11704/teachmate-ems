package com.ems.teachmate.curriculum.domain.model;

import com.ems.teachmate.curriculum.domain.exception.CurriculumVersionConflictException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Immutable content of one curriculum version. */
public record Curriculum(
    UUID id,
    UUID subjectId,
    String code,
    String name,
    String gradeLevel,
    String version,
    CurriculumOwnership ownership,
    UUID workspaceId,
    UUID ownerAccountId,
    UUID sourceCurriculumId,
    String author,
    String source,
    List<CurriculumItem> items) {
  public Curriculum {
    id = CurriculumFields.id(id, "ID khung chương trình");
    subjectId = CurriculumFields.id(subjectId, "ID môn học");
    code = CurriculumFields.text(code, "Mã khung chương trình");
    name = CurriculumFields.text(name, "Tên khung chương trình");
    gradeLevel = CurriculumFields.text(gradeLevel, "Khối lớp");
    version = CurriculumFields.text(version, "Phiên bản");
    author = CurriculumFields.text(author, "Tác giả");
    source = CurriculumFields.text(source, "Nguồn");
    if (ownership == null) {
      throw new InvalidCurriculumException("Phạm vi sở hữu không được để trống.");
    }
    if (ownership == CurriculumOwnership.PLATFORM
        && (workspaceId != null || ownerAccountId != null)) {
      throw new InvalidCurriculumException("Khung chuẩn không thuộc workspace hoặc giáo viên.");
    }
    if (ownership == CurriculumOwnership.TEACHER
        && (workspaceId == null || ownerAccountId == null)) {
      throw new InvalidCurriculumException("Khung riêng phải có workspace và giáo viên sở hữu.");
    }
    if (id.equals(sourceCurriculumId)) {
      throw new InvalidCurriculumException("Khung chương trình không được lấy chính nó làm nguồn.");
    }
    validateItems(id, items);
    items = List.copyOf(items);
  }

  private static void validateItems(UUID id, List<CurriculumItem> candidates) {
    if (candidates == null || candidates.isEmpty()) {
      throw new InvalidCurriculumException("Khung chương trình phải có chương/bài học.");
    }
    Map<UUID, CurriculumItem> byId = new HashMap<>();
    Set<String> codes = new HashSet<>();
    Map<UUID, Set<Integer>> siblingPositions = new HashMap<>();
    for (CurriculumItem item : candidates) {
      if (item == null || !id.equals(item.curriculumId())) {
        throw new InvalidCurriculumException("Chương/bài học phải thuộc đúng khung chương trình.");
      }
      if (byId.containsKey(item.id()) || !codes.add(item.code())) {
        throw new InvalidCurriculumException(
            "ID và mã chương/bài học không được trùng trong khung.");
      }
      byId.put(item.id(), item);
      Set<Integer> positions = siblingPositions.get(item.parentId());
      if (positions == null) {
        positions = new HashSet<>();
        siblingPositions.put(item.parentId(), positions);
      }
      if (!positions.add(item.position())) {
        throw new InvalidCurriculumException(
            "Các mục cùng cấp và cùng cha không được trùng thứ tự.");
      }
    }
    for (CurriculumItem item : candidates) {
      if (item.type() == CurriculumItemType.LESSON) {
        CurriculumItem parent = byId.get(item.parentId());
        if (parent == null || parent.type() != CurriculumItemType.CHAPTER) {
          throw new InvalidCurriculumException("Bài học phải thuộc một chương trong cùng khung.");
        }
      }
    }
  }

  public void verifyReplay(Curriculum incoming) {
    if (incoming == null
        || !code.equals(incoming.code)
        || !version.equals(incoming.version)
        || ownership != incoming.ownership
        || !Objects.equals(workspaceId, incoming.workspaceId)
        || !Objects.equals(ownerAccountId, incoming.ownerAccountId)) {
      throw new InvalidCurriculumException(
          "Chỉ đối chiếu retry của cùng mã, phiên bản và phạm vi sở hữu.");
    }
    if (!subjectId.equals(incoming.subjectId)
        || !name.equals(incoming.name)
        || !gradeLevel.equals(incoming.gradeLevel)
        || !author.equals(incoming.author)
        || !source.equals(incoming.source)
        || !Objects.equals(sourceCurriculumId, incoming.sourceCurriculumId)
        || items.size() != incoming.items.size()) {
      throw new CurriculumVersionConflictException();
    }
    Map<String, CurriculumItem> incomingByCode = new HashMap<>();
    Map<UUID, String> incomingCodesById = new HashMap<>();
    Map<UUID, String> currentCodesById = new HashMap<>();
    for (CurriculumItem item : incoming.items) {
      incomingByCode.put(item.code(), item);
      incomingCodesById.put(item.id(), item.code());
    }
    for (CurriculumItem item : items) {
      currentCodesById.put(item.id(), item.code());
    }
    for (CurriculumItem item : items) {
      CurriculumItem other = incomingByCode.get(item.code());
      if (other == null
          || item.type() != other.type()
          || !item.name().equals(other.name())
          || item.position() != other.position()
          || !Objects.equals(item.sourceItemId(), other.sourceItemId())
          || !Objects.equals(
              currentCodesById.get(item.parentId()), incomingCodesById.get(other.parentId()))) {
        throw new CurriculumVersionConflictException();
      }
    }
  }
}
