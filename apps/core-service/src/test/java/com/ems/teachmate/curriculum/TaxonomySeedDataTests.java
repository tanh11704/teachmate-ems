package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.TeachMateApplication;
import com.ems.teachmate.curriculum.application.command.TaxonomySeedFile;
import com.ems.teachmate.curriculum.infrastructure.seed.TaxonomySeedRunner;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

class TaxonomySeedDataTests {
  private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine");
  private static ConfigurableApplicationContext context;
  private static JdbcTemplate jdbc;

  @BeforeAll
  static void start() {
    POSTGRES.start();
    context =
        new SpringApplicationBuilder(TeachMateApplication.class)
            .profiles("test")
            .run(
                "--server.port=0",
                "--teachmate.curriculum.taxonomy-seed.enabled=true",
                "--spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                "--spring.datasource.username=" + POSTGRES.getUsername(),
                "--spring.datasource.password=" + POSTGRES.getPassword());
    jdbc = context.getBean(JdbcTemplate.class);
  }

  @AfterAll
  static void stop() {
    if (context != null) context.close();
    POSTGRES.stop();
  }

  @Test
  void loadsMathematicsWithVerbatimNamesAndOrder() {
    assertCounts("toan-12", 6, 13, 49);
    assertNode("toan-12", "Toán", 0);
    assertNode("toan-12/c1", "Ứng dụng đạo hàm để khảo sát và vẽ đồ thị của hàm số", 0);
    assertNode("toan-12/c1/b1", "Tính đơn điệu của hàm số", 0);
    assertNode("toan-12/c1/b1/k1", "Tính đồng biến, nghịch biến của hàm số", 0);
    assertNode("toan-12/c6/b1/k3", "Sơ đồ hình cây tính xác suất có điều kiện", 2);
    assertMetadata(
        "toan-12",
        "Chương trình GDPT môn Toán 2018, ban hành kèm Thông tư 32/2018/TT-BGDĐT, phần Lớp 12");
  }

  @Test
  void loadsBiologyWithVerbatimNamesAndOrder() {
    assertCounts("sinh-12", 3, 17, 64);
    assertNode("sinh-12", "Sinh học", 0);
    assertNode("sinh-12/c1", "Di truyền học", 0);
    assertNode("sinh-12/c1/b1", "Di truyền phân tử", 0);
    assertNode("sinh-12/c1/b1/k1", "Cấu trúc và chức năng của gene", 0);
    assertNode("sinh-12/c3/b6/k3", "Phát triển bền vững", 2);
    assertMetadata(
        "sinh-12",
        "Chương trình GDPT môn Sinh học 2018, Thông tư 32/2018/TT-BGDĐT; cấp concept là bản nháp, cần giáo viên Sinh rà trước khi phát hành");
  }

  @Test
  void keepsEveryNumberedKeyUniqueAndDoesNotChangeRowsOrPublishOnRerun() throws Exception {
    List<String> keys = new ArrayList<>();
    for (String root : List.of("toan-12", "sinh-12")) {
      TaxonomySeedFile file =
          context
              .getBean(ObjectMapper.class)
              .readValue(
                  new ClassPathResource("taxonomy/gdpt-2018/" + root + ".json")
                      .getContentAsByteArray(),
                  TaxonomySeedFile.class);
      assertKey(keys, file.subject().key(), root);
      for (int c = 0; c < file.chapters().size(); c++) {
        TaxonomySeedFile.Chapter chapter = file.chapters().get(c);
        assertKey(keys, chapter.key(), root + "/c" + (c + 1));
        for (int b = 0; b < chapter.lessons().size(); b++) {
          TaxonomySeedFile.Lesson lesson = chapter.lessons().get(b);
          assertKey(keys, lesson.key(), chapter.key() + "/b" + (b + 1));
          for (int k = 0; k < lesson.concepts().size(); k++)
            assertKey(keys, lesson.concepts().get(k).key(), lesson.key() + "/k" + (k + 1));
        }
      }
    }
    assertThat(keys).doesNotHaveDuplicates().hasSize(154);
    assertThat(jdbc.queryForList("SELECT key FROM curriculum.taxonomy_seed_entries", String.class))
        .containsExactlyInAnyOrderElementsOf(keys);
    List<List<Map<String, Object>>> before = rows();
    assertThat(before).extracting(List::size).containsExactly(2, 39, 113, 154, 154, 0, 0);
    context.getBean(TaxonomySeedRunner.class).run(null);
    assertThat(rows()).isEqualTo(before);
  }

  private static void assertKey(List<String> keys, String actual, String expected) {
    assertThat(actual).isEqualTo(expected);
    keys.add(actual);
  }

  private static void assertCounts(String key, long chapters, long lessons, long concepts) {
    assertThat(
            jdbc.queryForMap(
                """
        SELECT
          (SELECT count(*) FROM curriculum.topics WHERE subject_id = s.id AND kind = 'CHAPTER') AS chapters,
          (SELECT count(*) FROM curriculum.topics WHERE subject_id = s.id AND kind = 'LESSON') AS lessons,
          (SELECT count(*) FROM curriculum.concepts WHERE subject_id = s.id) AS concepts
        FROM curriculum.subjects s JOIN curriculum.taxonomy_seed_entries e ON e.node_id = s.id
        WHERE e.key = ?
        """,
                key))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of("chapters", chapters, "lessons", lessons, "concepts", concepts));
  }

  private static void assertNode(String key, String name, int order) {
    assertThat(
            jdbc.queryForMap(
                """
        WITH nodes AS (
          SELECT id, name, 0 AS sort_order FROM curriculum.subjects
          UNION ALL SELECT id, name, sort_order FROM curriculum.topics
          UNION ALL SELECT id, name, sort_order FROM curriculum.concepts
        )
        SELECT n.name, n.sort_order FROM nodes n
        JOIN curriculum.taxonomy_seed_entries e ON e.node_id = n.id WHERE e.key = ?
        """,
                key))
        .containsExactlyInAnyOrderEntriesOf(Map.of("name", name, "sort_order", order));
  }

  private static void assertMetadata(String key, String source) {
    assertThat(
            jdbc.queryForList(
                """
        SELECT DISTINCT source, author, seed_version FROM curriculum.taxonomy_seed_entries
        WHERE key = ? OR key LIKE ?
        """,
                key,
                key + "/%"))
        .containsExactly(
            Map.of("source", source, "author", "TeachMate Content", "seed_version", 1));
    assertThat(
            jdbc.queryForMap(
                """
        SELECT grade_level, framework FROM curriculum.subjects s
        JOIN curriculum.taxonomy_seed_entries e ON e.node_id = s.id WHERE e.key = ?
        """,
                key))
        .containsExactlyInAnyOrderEntriesOf(
            Map.of("grade_level", "Lớp 12", "framework", "GDPT 2018"));
  }

  private static List<List<Map<String, Object>>> rows() {
    return List.of(
            "subjects",
            "topics",
            "concepts",
            "taxonomy_seed_entries",
            "change_log",
            "taxonomy_releases",
            "taxonomy_release_nodes")
        .stream()
        .map(table -> jdbc.queryForList("SELECT * FROM curriculum." + table + " ORDER BY 1"))
        .toList();
  }
}
