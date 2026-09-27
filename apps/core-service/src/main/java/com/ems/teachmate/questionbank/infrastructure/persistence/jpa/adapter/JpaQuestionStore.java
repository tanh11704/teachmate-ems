package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.QuestionPage;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.domain.model.CognitiveLevel;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper.QuestionMapper;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionRepository;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaQuestionStore implements QuestionStore {
  private final JpaQuestionRepository repository;
  private final QuestionMapper mapper;

  @Override
  public Question save(Question question) {
    return mapper.toDomain(repository.save(mapper.toEntity(question)));
  }

  @Override
  public Optional<Question> findById(UUID workspaceId, UUID questionId) {
    return repository.findByIdAndWorkspaceId(questionId, workspaceId).map(mapper::toDomain);
  }

  @Override
  public QuestionPage search(
      UUID workspaceId, String query, CognitiveLevel cognitiveLevel, int page, int size) {
    Specification<QuestionEntity> specification =
        (root, ignored, builder) -> builder.equal(root.get("workspaceId"), workspaceId);
    if (query != null) {
      var pattern = "%" + query.toLowerCase(Locale.ROOT) + "%";
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.or(
                      builder.like(builder.lower(root.get("content")), pattern),
                      builder.like(
                          builder.lower(builder.coalesce(root.get("source"), "")), pattern)));
    }
    if (cognitiveLevel != null) {
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.equal(root.get("cognitiveLevel"), cognitiveLevel));
    }
    var pageable =
        PageRequest.of(page, size, Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id")));
    var result = repository.findAll(specification, pageable);
    return new QuestionPage(
        result.stream().map(mapper::toDomain).toList(),
        result.getNumber(),
        result.getSize(),
        result.getTotalElements(),
        result.getTotalPages(),
        result.hasNext());
  }
}
