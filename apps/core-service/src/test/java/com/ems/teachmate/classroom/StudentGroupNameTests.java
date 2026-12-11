package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.classroom.domain.exception.StudentGroupRejectedException;
import com.ems.teachmate.classroom.domain.model.StudentGroup;
import java.text.Normalizer;
import org.junit.jupiter.api.Test;

class StudentGroupNameTests {
  @Test
  void trimsAndNormalizesWithoutCollapsingSpaces() {
    assertThat(
            StudentGroup.normalizeName(
                "  " + Normalizer.normalize("Nhóm  một", Normalizer.Form.NFD) + "  "))
        .isEqualTo("Nhóm  một");
  }

  @Test
  void acceptsHundredVietnameseCodePoints() {
    assertThat(
            StudentGroup.normalizeName(Normalizer.normalize("ế".repeat(100), Normalizer.Form.NFD)))
        .isEqualTo("ế".repeat(100));
  }

  @Test
  void acceptsSupplementaryCodePoints() {
    assertThat(StudentGroup.normalizeName("😀".repeat(100))).isEqualTo("😀".repeat(100));
  }

  @Test
  void rejectsInvalidNames() {
    for (String name : new String[] {null, "", "  ", "ế".repeat(101), "a\nb", "a\u007fb"})
      assertThatThrownBy(() -> StudentGroup.normalizeName(name))
          .isInstanceOf(StudentGroupRejectedException.class)
          .hasMessage("Tên nhóm phải có từ 1 đến 100 ký tự.");
  }
}
