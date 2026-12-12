package com.ems.teachmate.curriculum;

import static org.assertj.core.api.Assertions.assertThat;

import com.ems.teachmate.curriculum.domain.model.CurriculumNodeType;
import com.ems.teachmate.curriculum.domain.model.TaxonomyChange;
import com.ems.teachmate.curriculum.domain.model.TaxonomyChangeType;
import com.ems.teachmate.curriculum.domain.model.TaxonomyDiff;
import com.ems.teachmate.curriculum.domain.model.TaxonomyNodeStatus;
import com.ems.teachmate.curriculum.domain.model.TaxonomyPrerequisite;
import com.ems.teachmate.curriculum.domain.model.TaxonomyReleaseNode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class TaxonomyDiffTests {
  private final UUID id = UUID.randomUUID();
  private final UUID conceptId = UUID.randomUUID();
  private final TaxonomyReleaseNode subject = fixture(id, CurriculumNodeType.SUBJECT, "Subject");

  @ParameterizedTest
  @EnumSource(
      value = TaxonomyChangeType.class,
      mode = EnumSource.Mode.EXCLUDE,
      names = {"PREREQUISITE_ADDED", "PREREQUISITE_REMOVED"})
  void detectsEachChange(TaxonomyChangeType type) {
    TaxonomyReleaseNode before = node("Before", null, null, 0, type == TaxonomyChangeType.RESTORED);
    TaxonomyReleaseNode after =
        node(
            type == TaxonomyChangeType.RENAMED ? "After" : "Before",
            type == TaxonomyChangeType.MOVED ? UUID.randomUUID() : null,
            type == TaxonomyChangeType.DESCRIPTION_CHANGED ? "Description" : null,
            type == TaxonomyChangeType.REORDERED ? 1 : 0,
            type == TaxonomyChangeType.HIDDEN);
    List<TaxonomyChange> changes =
        TaxonomyDiff.compare(
            type == TaxonomyChangeType.ADDED ? List.of(subject) : List.of(subject, before),
            type == TaxonomyChangeType.REMOVED ? List.of(subject) : List.of(subject, after));
    assertThat(changes).extracting(TaxonomyChange::change).containsExactly(type);
    assertThat(changes.getFirst().subjectId()).isEqualTo(id);
    assertThat(changes.getFirst().subjectName()).isEqualTo("Subject");
  }

  @Test
  void movingAndChangingOrderOnlyReportsMoved() {
    TaxonomyReleaseNode before = node("Same", UUID.randomUUID(), null, 0, false);
    TaxonomyReleaseNode after = node("Same", UUID.randomUUID(), null, 9, false);
    assertThat(TaxonomyDiff.compare(List.of(subject, before), List.of(subject, after)))
        .extracting(TaxonomyChange::change)
        .containsExactly(TaxonomyChangeType.MOVED);
  }

  @Test
  void ignoresSnapshotIdentityAndResolvesNamesForRemovedNodes() {
    TaxonomyReleaseNode child = node("Same", id, null, 0, false);
    assertThat(
            TaxonomyDiff.compare(
                List.of(subject, child), List.of(subject, node("Same", id, null, 0, false))))
        .isEmpty();
    assertThat(TaxonomyDiff.compare(List.of(), List.of())).isEmpty();
    TaxonomyChange removed = TaxonomyDiff.compare(List.of(subject, child), List.of()).getLast();
    assertThat(removed.subjectName()).isEqualTo("Subject");
    assertThat(removed.subjectId()).isEqualTo(id);
    assertThat(removed.parentNameBefore()).isEqualTo("Subject");
    assertThat(removed.parentNameAfter()).isNull();
  }

  @Test
  void sortsUnorderedSubjectsLevelsNamesAndIds() {
    TaxonomyReleaseNode alpha = fixture(id, CurriculumNodeType.SUBJECT, "Alpha");
    TaxonomyReleaseNode zeta = fixture(UUID.randomUUID(), CurriculumNodeType.SUBJECT, "Zeta");
    TaxonomyReleaseNode chapter = fixture(id, CurriculumNodeType.CHAPTER, "Z chapter");
    TaxonomyReleaseNode lesson = fixture(id, CurriculumNodeType.LESSON, "A lesson");
    TaxonomyReleaseNode concept = fixture(id, CurriculumNodeType.CONCEPT, "A concept");
    TaxonomyReleaseNode last = fixture(id, CurriculumNodeType.CONCEPT, "Z concept");
    TaxonomyReleaseNode same = fixture(id, CurriculumNodeType.CONCEPT, "A concept");
    List<TaxonomyReleaseNode> unordered =
        List.of(last, lesson, zeta, same, chapter, concept, alpha);
    List<TaxonomyChange> changes = TaxonomyDiff.compare(List.of(), unordered);
    List<UUID> tied = List.of(concept.nodeId(), same.nodeId()).stream().sorted().toList();
    assertThat(changes)
        .extracting(TaxonomyChange::nodeId)
        .containsExactly(
            alpha.nodeId(),
            chapter.nodeId(),
            lesson.nodeId(),
            tied.getFirst(),
            tied.getLast(),
            last.nodeId(),
            zeta.nodeId());
    assertThat(TaxonomyDiff.compare(List.of(), unordered.reversed())).isEqualTo(changes);
    TaxonomyReleaseNode renamed = node("Renamed", null, "Description", 0, false);
    assertThat(
            TaxonomyDiff.compare(
                List.of(subject, node("Old", null, null, 0, false)), List.of(subject, renamed)))
        .extracting(TaxonomyChange::change)
        .containsExactly(TaxonomyChangeType.RENAMED, TaxonomyChangeType.DESCRIPTION_CHANGED);
  }

  @Test
  void usesDraftSubjectNameForExistingNodes() {
    TaxonomyReleaseNode renamed = fixture(id, CurriculumNodeType.SUBJECT, "New subject");
    TaxonomyReleaseNode before = node("Before", id, null, 0, false);
    TaxonomyReleaseNode after = node("After", id, null, 0, false);
    assertThat(TaxonomyDiff.compare(List.of(subject, before), List.of(after, renamed)))
        .allSatisfy(change -> assertThat(change.subjectName()).isEqualTo("New subject"));
  }

  @Test
  void sortsVietnameseNamesIncludingLowercase() {
    List<TaxonomyReleaseNode> nodes =
        List.of(
            fixture(UUID.randomUUID(), CurriculumNodeType.SUBJECT, "Ôn tập"),
            fixture(UUID.randomUUID(), CurriculumNodeType.SUBJECT, "Đại số"),
            fixture(UUID.randomUUID(), CurriculumNodeType.SUBJECT, "an toàn"));
    assertThat(TaxonomyDiff.compare(List.of(), nodes))
        .extracting(TaxonomyChange::subjectName)
        .containsExactly("an toàn", "Đại số", "Ôn tập");
    TaxonomyReleaseNode a = fixture(id, CurriculumNodeType.CONCEPT, "Ôn tập");
    TaxonomyReleaseNode b = fixture(id, CurriculumNodeType.CONCEPT, "Đại số");
    TaxonomyReleaseNode c = fixture(id, CurriculumNodeType.CONCEPT, "an toàn");
    assertThat(TaxonomyDiff.compare(List.of(subject), List.of(subject, a, b, c)))
        .extracting(TaxonomyChange::nameAfter)
        .containsExactly("an toàn", "Đại số", "Ôn tập");
  }

  @Test
  void comparesDirectedEdgesByEndpointIdsAndUsesNamesFromTheCorrespondingSnapshot() {
    TaxonomyReleaseNode first = fixture(id, CurriculumNodeType.CONCEPT, "Đạo hàm");
    TaxonomyReleaseNode second = fixture(id, CurriculumNodeType.CONCEPT, "Cực trị");
    TaxonomyPrerequisite oldEdge = new TaxonomyPrerequisite(first.nodeId(), second.nodeId());
    TaxonomyPrerequisite reversed = new TaxonomyPrerequisite(second.nodeId(), first.nodeId());
    List<TaxonomyReleaseNode> nodes = List.of(subject, first, second);

    assertThat(TaxonomyDiff.compare(nodes, nodes, List.of(oldEdge), List.of(oldEdge))).isEmpty();
    List<TaxonomyChange> changes =
        TaxonomyDiff.compare(nodes, nodes, List.of(oldEdge), List.of(reversed));
    assertThat(changes)
        .extracting(TaxonomyChange::change)
        .containsExactlyInAnyOrder(
            TaxonomyChangeType.PREREQUISITE_ADDED, TaxonomyChangeType.PREREQUISITE_REMOVED);
    assertThat(changes)
        .filteredOn(change -> change.change() == TaxonomyChangeType.PREREQUISITE_REMOVED)
        .singleElement()
        .satisfies(
            change -> {
              assertThat(change.nameBefore()).isEqualTo("Cực trị");
              assertThat(change.relatedName()).isEqualTo("Đạo hàm");
            });
  }

  private TaxonomyReleaseNode fixture(UUID subjectId, CurriculumNodeType type, String name) {
    UUID nodeId = type == CurriculumNodeType.SUBJECT ? subjectId : UUID.randomUUID();
    return new TaxonomyReleaseNode(
        id, nodeId, type, subjectId, null, name, null, null, null, TaxonomyNodeStatus.ACTIVE, 0);
  }

  private TaxonomyReleaseNode node(
      String name, UUID parent, String description, int order, boolean hidden) {
    return new TaxonomyReleaseNode(
        UUID.randomUUID(),
        conceptId,
        CurriculumNodeType.CONCEPT,
        id,
        parent,
        name,
        description,
        null,
        null,
        hidden ? TaxonomyNodeStatus.ARCHIVED : TaxonomyNodeStatus.ACTIVE,
        order);
  }
}
