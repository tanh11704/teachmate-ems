package com.ems.teachmate.questionbank.application.service;

import com.ems.teachmate.questionbank.application.command.SaveQuestionCommand;
import com.ems.teachmate.questionbank.application.port.out.ConceptCatalog;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionConceptSelectionException;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionConceptMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Resolves the concepts of a save request into legacy tags and curriculum concept mappings. */
@Component
public class QuestionConceptSelector {
  private final ConceptCatalog catalog;

  public QuestionConceptSelector(ConceptCatalog catalog) {
    this.catalog = catalog;
  }

  public record Selection(List<String> legacyTags, List<QuestionConceptMapping> mappings) {}

  /**
   * Requests without {@code conceptIds} come from clients that only know free-form tags: the tags
   * are saved and existing mappings stay untouched. Requests with {@code conceptIds} replace the
   * mappings and retire the legacy tags of the question.
   *
   * @param existing the stored question, or {@code null} when creating
   */
  public Selection select(SaveQuestionCommand command, Question existing) {
    List<UUID> ids = command.conceptIds();
    UUID primary = command.primaryConceptId();
    if (ids == null) {
      if (primary != null)
        throw new InvalidQuestionConceptSelectionException(List.of("/primaryConceptId"));
      return new Selection(
          normalizeTags(command.concepts()),
          existing == null ? List.of() : existing.conceptMappings());
    }
    List<String> invalid = new ArrayList<String>();
    if (command.concepts() != null && !command.concepts().isEmpty()) invalid.add("/concepts");
    // A mapping made while the concept was selectable survives the concept being archived later.
    Set<UUID> kept =
        existing == null
            ? Set.of()
            : existing.conceptMappings().stream()
                .map(QuestionConceptMapping::conceptId)
                .collect(Collectors.toSet());
    List<UUID> added = ids.stream().filter(id -> !kept.contains(id)).distinct().toList();
    Set<UUID> selectable = added.isEmpty() ? Set.of() : catalog.selectable(command.tenant(), added);
    Set<UUID> accepted = new LinkedHashSet<UUID>();
    for (int index = 0; index < ids.size(); index++) {
      UUID id = ids.get(index);
      if (!(kept.contains(id) || selectable.contains(id)) || !accepted.add(id))
        invalid.add("/conceptIds/" + index);
    }
    if (primary != null && !ids.contains(primary)) invalid.add("/primaryConceptId");
    if (!invalid.isEmpty()) throw new InvalidQuestionConceptSelectionException(invalid);
    return new Selection(
        List.of(),
        accepted.stream().map(id -> new QuestionConceptMapping(id, id.equals(primary))).toList());
  }

  private static List<String> normalizeTags(List<String> tags) {
    LinkedHashMap<String, String> unique = new LinkedHashMap<String, String>();
    if (tags != null) {
      tags.stream()
          .filter(value -> value != null && !value.isBlank())
          .map(String::trim)
          .forEach(value -> unique.putIfAbsent(value.toLowerCase(Locale.ROOT), value));
    }
    return List.copyOf(unique.values());
  }
}
