package com.ems.teachmate.curriculum.domain.model;

import java.util.UUID;

public record Subject(UUID id, String code, String name) {
  public Subject {
    id = CurriculumFields.id(id, "ID môn học");
    code = CurriculumFields.text(code, "Mã môn học");
    name = CurriculumFields.text(name, "Tên môn học");
  }
}
