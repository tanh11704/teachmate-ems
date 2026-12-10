package com.ems.teachmate.questionbank.infrastructure.persistence.jpa.adapter;

import com.ems.teachmate.questionbank.application.port.out.QuestionPage;
import com.ems.teachmate.questionbank.application.port.out.QuestionSearchCriteria;
import com.ems.teachmate.questionbank.application.port.out.QuestionStore;
import com.ems.teachmate.questionbank.domain.exception.InvalidQuestionConceptSelectionException;
import com.ems.teachmate.questionbank.domain.model.EmpiricalDifficulty;
import com.ems.teachmate.questionbank.domain.model.Question;
import com.ems.teachmate.questionbank.domain.model.QuestionExposure;
import com.ems.teachmate.questionbank.domain.model.QuestionQuality;
import com.ems.teachmate.questionbank.domain.model.QuestionVisibility;
import com.ems.teachmate.questionbank.domain.service.QuestionDifficultyPolicyV1;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.entity.QuestionStatisticsEntity;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.mapper.QuestionMapper;
import com.ems.teachmate.questionbank.infrastructure.persistence.jpa.repository.JpaQuestionRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaQuestionStore implements QuestionStore {
  private static final String CONCEPT_REFERENCE = "fk_question_concept_mappings_concept";
  private final JpaQuestionRepository repository;
  private final QuestionMapper mapper;
  private final QuestionDifficultyPolicyV1 difficultyPolicy;

  @Override
  public List<Question> findDistributableCandidates(
      UUID workspaceId,
      UUID accountId,
      UUID conceptId,
      com.ems.teachmate.questionbank.domain.model.CognitiveLevel level,
      int limit) {
    Specification<QuestionEntity> specification =
        (root, query, builder) -> {
          query.distinct(true);
          return builder.and(
              builder.equal(root.get("workspaceId"), workspaceId),
              builder.notEqual(root.get("visibility"), QuestionVisibility.LICENSED),
              builder.or(
                  builder.notEqual(root.get("visibility"), QuestionVisibility.PRIVATE),
                  builder.equal(root.get("authorId"), accountId)),
              builder.or(
                  builder.and(
                      builder.equal(root.get("visibility"), QuestionVisibility.PRIVATE),
                      builder.equal(
                          root.get("lifecycle"),
                          com.ems.teachmate.questionbank.domain.model.QuestionLifecycle.READY)),
                  builder.and(
                      root.get("visibility")
                          .in(QuestionVisibility.ORGANIZATION, QuestionVisibility.PLATFORM),
                      builder.equal(
                          root.get("lifecycle"),
                          com.ems.teachmate.questionbank.domain.model.QuestionLifecycle.APPROVED))),
              builder.equal(root.join("conceptMappings").get("conceptId"), conceptId),
              builder.equal(root.get("cognitiveLevel"), level));
        };
    return repository.findAll(specification, PageRequest.of(0, limit, Sort.by("id"))).stream()
        .map(mapper::toDomain)
        .toList();
  }

  @Override
  public void delete(Question question) {
    repository.deleteById(question.id());
    repository.flush();
  }

  @Override
  public Question save(Question question) {
    try {
      return mapper.toDomain(repository.saveAndFlush(mapper.toEntity(question)));
    } catch (DataIntegrityViolationException exception) {
      // A platform draft concept is not locked while it is checked, so it can vanish before the
      // save.
      if (exception.getCause() instanceof ConstraintViolationException violation
          && CONCEPT_REFERENCE.equals(violation.getConstraintName()))
        throw new InvalidQuestionConceptSelectionException(List.of("/conceptIds"));
      throw exception;
    }
  }

  @Override
  public Optional<Question> findById(UUID workspaceId, UUID questionId) {
    return repository.findByIdAndWorkspaceId(questionId, workspaceId).map(mapper::toDomain);
  }

  @Override
  public Optional<Question> findForUpdate(UUID workspaceId, UUID questionId) {
    return repository.findForUpdate(workspaceId, questionId).map(mapper::toDomain);
  }

  @Override
  public Optional<UUID> findDuplicate(UUID workspaceId, String normalizedContent) {
    return repository.findDuplicate(workspaceId, normalizedContent);
  }

  @Override
  public QuestionPage search(QuestionSearchCriteria criteria) {
    Specification<QuestionEntity> specification =
        (root, ignored, builder) ->
            builder.and(
                builder.equal(root.get("workspaceId"), criteria.workspaceId()),
                builder.notEqual(root.get("visibility"), QuestionVisibility.LICENSED),
                builder.or(
                    builder.notEqual(root.get("visibility"), QuestionVisibility.PRIVATE),
                    builder.equal(root.get("authorId"), criteria.accountId())));
    if (criteria.query() != null) {
      String pattern = "%" + criteria.query().toLowerCase(Locale.ROOT) + "%";
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.or(
                      builder.like(builder.lower(root.get("content")), pattern),
                      builder.like(
                          builder.lower(builder.coalesce(root.get("source"), "")), pattern)));
    }
    if (criteria.subject() != null) {
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.equal(
                      builder.lower(root.get("subject")),
                      criteria.subject().toLowerCase(Locale.ROOT)));
    }
    if (criteria.concept() != null) {
      specification =
          specification.and(
              (root, query, builder) -> {
                query.distinct(true);
                return builder.equal(
                    builder.lower(root.join("concepts")),
                    criteria.concept().toLowerCase(Locale.ROOT));
              });
    }
    if (criteria.conceptId() != null) {
      specification =
          specification.and(
              (root, query, builder) -> {
                query.distinct(true);
                return builder.equal(
                    root.join("conceptMappings").get("conceptId"), criteria.conceptId());
              });
    }
    if (criteria.cognitiveLevel() != null) {
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.equal(root.get("cognitiveLevel"), criteria.cognitiveLevel()));
    }
    if (criteria.lifecycle() != null) {
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.equal(root.get("lifecycle"), criteria.lifecycle()));
    }
    if (criteria.difficulty() != null) {
      specification = specification.and(difficulty(criteria.difficulty()));
    }
    if (criteria.quality() != null) {
      specification = specification.and(quality(criteria.quality()));
    }
    if (criteria.exposure() != null) {
      specification = specification.and(exposure(criteria.exposure()));
    }
    if (criteria.visibility() != null) {
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.equal(root.get("visibility"), criteria.visibility()));
    }
    if (!criteria.excludedAuthorIds().isEmpty()) {
      specification =
          specification.and(
              (root, ignored, builder) ->
                  builder.not(root.get("authorId").in(criteria.excludedAuthorIds())));
    }
    PageRequest pageable =
        PageRequest.of(
            criteria.page(),
            criteria.size(),
            Sort.by(Sort.Order.desc("updatedAt"), Sort.Order.desc("id")));
    Page<QuestionEntity> result = repository.findAll(specification, pageable);
    return new QuestionPage(
        result.stream().map(mapper::toDomain).toList(),
        result.getNumber(),
        result.getSize(),
        result.getTotalElements(),
        result.getTotalPages(),
        result.hasNext());
  }

  private Specification<QuestionEntity> difficulty(EmpiricalDifficulty difficulty) {
    return (root, query, builder) -> {
      Subquery<UUID> statistics = query.subquery(UUID.class);
      Root<QuestionStatisticsEntity> stats = statistics.from(QuestionStatisticsEntity.class);
      Predicate eligible =
          builder.and(
              builder.equal(stats.get("questionId"), root.get("id")),
              builder.greaterThanOrEqualTo(
                  stats.get("sampleSize"), (long) difficultyPolicy.minSampleSize()));
      Predicate classified =
          switch (difficulty) {
            case INSUFFICIENT_DATA ->
                builder.not(
                    builder.exists(statistics.select(stats.get("questionId")).where(eligible)));
            case HARD ->
                builder.exists(
                    statistics
                        .select(stats.get("questionId"))
                        .where(
                            eligible,
                            builder.lessThan(
                                stats.get("correctRate"), difficultyPolicy.hardUpperBound())));
            case MEDIUM ->
                builder.exists(
                    statistics
                        .select(stats.get("questionId"))
                        .where(
                            eligible,
                            builder.greaterThanOrEqualTo(
                                stats.get("correctRate"), difficultyPolicy.hardUpperBound()),
                            builder.lessThanOrEqualTo(
                                stats.get("correctRate"), difficultyPolicy.mediumUpperBound())));
            case EASY ->
                builder.exists(
                    statistics
                        .select(stats.get("questionId"))
                        .where(
                            eligible,
                            builder.greaterThan(
                                stats.get("correctRate"), difficultyPolicy.mediumUpperBound())));
          };
      return classified;
    };
  }

  private Specification<QuestionEntity> quality(QuestionQuality quality) {
    return (root, query, builder) -> {
      Subquery<UUID> statistics = query.subquery(UUID.class);
      Root<QuestionStatisticsEntity> stats = statistics.from(QuestionStatisticsEntity.class);
      Predicate established =
          builder.exists(
              statistics
                  .select(stats.get("questionId"))
                  .where(
                      builder.equal(stats.get("questionId"), root.get("id")),
                      builder.greaterThanOrEqualTo(
                          stats.get("sampleSize"), (long) difficultyPolicy.minSampleSize())));
      return quality == QuestionQuality.SUFFICIENT_SAMPLE ? established : builder.not(established);
    };
  }

  private static Specification<QuestionEntity> exposure(QuestionExposure exposure) {
    return (root, query, builder) -> {
      Subquery<UUID> statistics = query.subquery(UUID.class);
      Root<QuestionStatisticsEntity> stats = statistics.from(QuestionStatisticsEntity.class);
      Predicate used =
          builder.exists(
              statistics
                  .select(stats.get("questionId"))
                  .where(
                      builder.equal(stats.get("questionId"), root.get("id")),
                      builder.greaterThan(stats.get("sampleSize"), 0L)));
      return exposure == QuestionExposure.USED ? used : builder.not(used);
    };
  }
}
