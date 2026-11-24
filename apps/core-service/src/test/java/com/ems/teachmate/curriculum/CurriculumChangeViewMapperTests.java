package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ems.teachmate.curriculum.application.query.CurriculumChangePage;
import com.ems.teachmate.curriculum.application.query.CurriculumChangePageView;
import com.ems.teachmate.curriculum.application.query.CurriculumChangeView;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.Subject;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.curriculum.presentation.mapper.CurriculumChangeViewMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

class CurriculumChangeViewMapperTests {
  private static final Instant NOW = Instant.parse("2026-11-01T00:00:00Z");
  private final CurriculumChangeViewMapper mapper =
      Mappers.getMapper(CurriculumChangeViewMapper.class);
  private final ObjectMapper json = JsonMapper.builder().findAndAddModules().build();
  private final UUID actor = UUID.randomUUID();
  private final Subject subject =
      Subject.create(UUID.randomUUID(), "Toán", "Lớp 10", null, actor, NOW);
  private final Topic chapter = Topic.createChapter(subject, "Chương 1", 0, actor, NOW);
  private final Topic oldLesson = Topic.createLesson(chapter, "Bài 1", 0, actor, NOW);
  private final Topic newLesson = Topic.createLesson(chapter, "Bài 2", 1, actor, NOW);
  private final Concept concept = Concept.create(oldLesson, "Mệnh đề", null, 0, actor, NOW);

  @Test
  void mapsCapturedLabelsAndSerializesOnlyTheApprovedHistoryFields() {
    Concept moved = concept.update("Mệnh đề toán học", null, NOW).moveTo(newLesson, 0, NOW);
    CurriculumChange change =
        CurriculumChange.moved(concept, moved, oldLesson, newLesson, actor, NOW);
    CurriculumChangeView view = mapper.toView(change);

    assertThat(view)
        .isEqualTo(
            new CurriculumChangeView(
                change.id(),
                "CONCEPT",
                concept.id(),
                "MOVED",
                "Mệnh đề",
                "Mệnh đề toán học",
                oldLesson.id(),
                newLesson.id(),
                "Bài 1",
                "Bài 2",
                null,
                null,
                actor,
                NOW));
    assertApprovedFields(json.valueToTree(view));
  }

  @Test
  void preservesItemOrderNullSnapshotsAndEveryPaginationField() {
    CurriculumChange created = CurriculumChange.created(subject, actor, NOW);
    CurriculumChange deleted =
        CurriculumChange.deleted(concept, oldLesson, actor, NOW.plusSeconds(1));
    CurriculumChangePage page =
        new CurriculumChangePage(List.of(deleted, created), 1, 2, 5, 3, true);
    CurriculumChangePageView view = mapper.toView(page);

    assertThat(view.items())
        .extracting(CurriculumChangeView::id)
        .containsExactly(deleted.id(), created.id());
    assertThat(view.items().getFirst().action()).isEqualTo("DELETED");
    assertThat(view.items().getFirst().nameAfter()).isNull();
    assertThat(view.items().getFirst().parentBefore()).isEqualTo(oldLesson.id());
    assertThat(view.items().getFirst().parentAfter()).isNull();
    assertThat(view.items().getLast().nodeType()).isEqualTo("SUBJECT");
    assertThat(view.items().getLast().nameBefore()).isNull();
    assertThat(view.items().getLast().parentNameBefore()).isNull();
    assertThat(view.items().getLast().parentNameAfter()).isNull();
    assertThat(view.page()).isEqualTo(1);
    assertThat(view.size()).isEqualTo(2);
    assertThat(view.totalItems()).isEqualTo(5);
    assertThat(view.totalPages()).isEqualTo(3);
    assertThat(view.hasNext()).isTrue();
    for (JsonNode item : json.valueToTree(view).path("items")) assertApprovedFields(item);
  }

  @Test
  void preservesEmptyPagesAndDefendsThePageViewFromCollectionMutation() {
    CurriculumChangePageView empty =
        mapper.toView(new CurriculumChangePage(List.of(), 4, 20, 0, 0, false));
    assertThat(empty.items()).isEmpty();
    assertThat(empty.page()).isEqualTo(4);
    assertThat(empty.hasNext()).isFalse();
    List<CurriculumChangeView> items = new ArrayList<>();
    items.add(mapper.toView(CurriculumChange.created(subject, actor, NOW)));
    CurriculumChangePageView view = new CurriculumChangePageView(items, 0, 20, 1, 1, false);
    items.clear();
    assertThat(view.items()).hasSize(1);
    assertThatThrownBy(() -> view.items().clear())
        .isInstanceOf(UnsupportedOperationException.class);
  }

  private void assertApprovedFields(JsonNode item) {
    List<String> fields =
        List.of(
            "id",
            "nodeType",
            "nodeId",
            "action",
            "nameBefore",
            "nameAfter",
            "parentBefore",
            "parentAfter",
            "parentNameBefore",
            "parentNameAfter",
            "relatedNodeId",
            "relatedName",
            "actorId",
            "occurredAt");
    assertThat(item.size()).isEqualTo(fields.size());
    for (String field : fields) assertThat(item.has(field)).as(field).isTrue();
    assertThat(item.has("workspaceId")).isFalse();
    assertThat(item.has("subjectId")).isFalse();
    assertThat(item.has("email")).isFalse();
  }
}
