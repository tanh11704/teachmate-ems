package com.ems.teachmate.curriculum.domain.model;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class TaxonomyDiff {
  private TaxonomyDiff() {}

  public static List<TaxonomyChange> compare(
      List<TaxonomyReleaseNode> published, List<TaxonomyReleaseNode> draft) {
    Map<UUID, TaxonomyReleaseNode> before = index(published);
    Map<UUID, TaxonomyReleaseNode> after = index(draft);
    List<TaxonomyChange> changes = new ArrayList<>();
    List<UUID> ids =
        Stream.concat(before.keySet().stream(), after.keySet().stream())
            .distinct()
            .sorted()
            .toList();
    for (UUID id : ids) {
      TaxonomyReleaseNode old = before.get(id), next = after.get(id);
      List<TaxonomyChangeType> types = new ArrayList<>();
      if (old == null) types.add(TaxonomyChangeType.ADDED);
      else if (next == null) types.add(TaxonomyChangeType.REMOVED);
      else {
        if (!old.name().equals(next.name())) types.add(TaxonomyChangeType.RENAMED);
        if (!Objects.equals(old.description(), next.description())
            || !Objects.equals(old.gradeLevel(), next.gradeLevel())
            || !Objects.equals(old.framework(), next.framework()))
          types.add(TaxonomyChangeType.DESCRIPTION_CHANGED);
        if (!Objects.equals(old.parentId(), next.parentId())
            || !old.subjectId().equals(next.subjectId())) types.add(TaxonomyChangeType.MOVED);
        if (!types.contains(TaxonomyChangeType.MOVED) && old.sortOrder() != next.sortOrder())
          types.add(TaxonomyChangeType.REORDERED);
        if (old.status() != next.status())
          types.add(
              next.status() == TaxonomyNodeStatus.ARCHIVED
                  ? TaxonomyChangeType.HIDDEN
                  : TaxonomyChangeType.RESTORED);
      }
      TaxonomyReleaseNode node = next == null ? old : next;
      TaxonomyReleaseNode subject = (next == null ? before : after).get(node.subjectId());
      for (TaxonomyChangeType type : types) {
        changes.add(
            new TaxonomyChange(
                node.subjectId(),
                subject.name(),
                node.nodeType(),
                id,
                type,
                old == null ? null : old.name(),
                next == null ? null : next.name(),
                parentName(old, before),
                parentName(next, after)));
      }
    }
    Collator names = Collator.getInstance(Locale.forLanguageTag("vi"));
    changes.sort(
        Comparator.comparing(TaxonomyChange::subjectName, names)
            .thenComparing(TaxonomyChange::nodeType)
            .thenComparing(
                change -> change.nameAfter() == null ? change.nameBefore() : change.nameAfter(),
                names)
            .thenComparing(TaxonomyChange::nodeId)
            .thenComparing(TaxonomyChange::change));
    return List.copyOf(changes);
  }

  private static Map<UUID, TaxonomyReleaseNode> index(List<TaxonomyReleaseNode> nodes) {
    return nodes.stream()
        .collect(Collectors.toMap(TaxonomyReleaseNode::nodeId, Function.identity()));
  }

  private static String parentName(TaxonomyReleaseNode node, Map<UUID, TaxonomyReleaseNode> nodes) {
    if (node == null || node.parentId() == null) return null;
    TaxonomyReleaseNode parent = nodes.get(node.parentId());
    return parent == null ? null : parent.name();
  }
}
