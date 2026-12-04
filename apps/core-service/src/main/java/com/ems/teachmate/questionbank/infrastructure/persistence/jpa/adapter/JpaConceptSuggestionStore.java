package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.ConceptSuggestionStore;
import com.ems.teachmate.questionbank.domain.model.ConceptSuggestion;
import com.ems.teachmate.questionbank.domain.model.SuggestionStatus;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionImportConceptSuggestionEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper.ConceptSuggestionMapper;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionImportConceptSuggestionRepository;
import jakarta.persistence.EntityManager;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaConceptSuggestionStore implements ConceptSuggestionStore {
  private final JpaQuestionImportConceptSuggestionRepository repository;
  private final ConceptSuggestionMapper mapper;
  private final EntityManager entities;

  @Override
  public List<ConceptSuggestion> forImport(UUID workspaceId, UUID importId) {
    return repository
        .findByWorkspaceIdAndImportIdAndStatusIn(
            workspaceId,
            importId,
            EnumSet.of(SuggestionStatus.SUGGESTED, SuggestionStatus.CONFIRMED))
        .stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public List<ConceptSuggestion> findByIds(UUID workspaceId, UUID importId, Collection<UUID> ids) {
    if (ids.isEmpty()) return List.of();
    return repository.findByWorkspaceIdAndImportIdAndIdIn(workspaceId, importId, ids).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public void saveAll(List<ConceptSuggestion> suggestions) {
    if (suggestions.isEmpty()) return;
    UUID workspaceId = suggestions.getFirst().workspaceId();
    UUID importId = suggestions.getFirst().importId();
    if (suggestions.stream()
        .anyMatch(
            row -> !workspaceId.equals(row.workspaceId()) || !importId.equals(row.importId()))) {
      throw new IllegalArgumentException("Các gợi ý phải thuộc cùng một bản nhập.");
    }
    Map<UUID, QuestionImportConceptSuggestionEntity> existing =
        repository
            .findByWorkspaceIdAndImportIdAndIdIn(
                workspaceId, importId, suggestions.stream().map(ConceptSuggestion::id).toList())
            .stream()
            .collect(
                Collectors.toMap(
                    QuestionImportConceptSuggestionEntity::getId, Function.identity()));
    for (ConceptSuggestion suggestion : suggestions) {
      QuestionImportConceptSuggestionEntity entity = existing.get(suggestion.id());
      if (entity == null) {
        entities.persist(mapper.toEntity(suggestion));
      } else {
        entity.setStatus(suggestion.status());
        entity.setPrimary(suggestion.primary());
        entity.setReviewedBy(suggestion.reviewedBy());
        entity.setReviewedAt(suggestion.reviewedAt());
        entity.setReviewMode(suggestion.reviewMode());
      }
    }
    // Regeneration retires old rows before inserting new ones for the same concept.
    entities.flush();
  }
}
