package com.ems.teachmate.classroom;

import static org.assertj.core.api.Assertions.*;

import com.ems.teachmate.classroom.domain.exception.InvalidAcademicYearException;
import com.ems.teachmate.classroom.domain.model.Classroom;
import org.junit.jupiter.api.Test;

class AcademicYearTests {
  @Test
  void normalizesOptionalConsecutiveYears() {
    assertThat(Classroom.normalizeAcademicYear(null)).isNull();
    assertThat(Classroom.normalizeAcademicYear("  ")).isNull();
    assertThat(Classroom.normalizeAcademicYear(" 2026-2027 ")).isEqualTo("2026-2027");
    assertThat(Classroom.normalizeAcademicYear("1999-2000")).isEqualTo("1999-2000");
  }

  @Test
  void rejectsInvalidYears() {
    for (String value :
        new String[] {"2026-2028", "26-27", "abcd-efgh", "2026-2026", "9999-0000"}) {
      assertThatThrownBy(() -> Classroom.normalizeAcademicYear(value))
          .isInstanceOf(InvalidAcademicYearException.class);
    }
  }
}
