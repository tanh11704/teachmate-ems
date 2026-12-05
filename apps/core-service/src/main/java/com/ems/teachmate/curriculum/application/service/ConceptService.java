package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.command.CreateConceptCommand;
import com.ems.teachmate.curriculum.application.command.ReorderConceptsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateConceptCommand;
import com.ems.teachmate.curriculum.application.port.in.ConceptUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.CurriculumChangeStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.ConceptView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumErrorCode;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.exception.InvalidCurriculumDataException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.CurriculumChange;
import com.ems.teachmate.curriculum.domain.model.SiblingOrder;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConceptService implements ConceptUseCase {
  private final ConceptStore concepts;
  private final TopicStore topics;
  private final CurriculumChangeStore changes;
  private final CurriculumAccess access;
  private final Clock clock;

  public ConceptService(
      ConceptStore concepts,
      TopicStore topics,
      CurriculumChangeStore changes,
      CurriculumAccess access,
      Clock clock) {
    this.concepts = concepts;
    this.topics = topics;
    this.changes = changes;
    this.access = access;
    this.clock = clock;
  }

  @Override
  @Transactional
  public ConceptView create(CreateConceptCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    access.activeSubjectOfTopic(tenant, command.lessonId());
    Topic lesson = findTopic(tenant, command.lessonId());
    Instant now = clock.instant();
    Concept concept =
        Concept.create(
            lesson,
            command.name(),
            command.description(),
            nextSortOrder(tenant, lesson.id()),
            tenant.accountId(),
            now);
    Concept saved = concepts.create(tenant, concept);
    changes.append(
        tenant, List.of(CurriculumChange.created(saved, lesson, tenant.accountId(), now)));
    return ConceptView.from(saved);
  }

  @Override
  @Transactional
  public ConceptView update(UpdateConceptCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    access.activeSubjectOfConcept(tenant, command.conceptId());
    Concept concept = find(tenant, command.conceptId());
    concept.requireActive();
    Instant now = clock.instant();
    Concept updated = concept;
    if (command.name() != null || command.description() != null)
      updated =
          concept.update(
              command.name() == null ? concept.name() : command.name(),
              command.description() == null ? concept.description() : command.description(),
              now);
    Topic oldLesson = null;
    Topic newLesson = null;
    if (command.lessonId() != null && !command.lessonId().equals(concept.topicId())) {
      newLesson = findTopic(tenant, command.lessonId());
      updated = updated.moveTo(newLesson, nextSortOrder(tenant, command.lessonId()), now);
      oldLesson = findTopic(tenant, concept.topicId());
    }
    Concept saved = concepts.save(tenant, updated);
    List<CurriculumChange> history = new ArrayList<>();
    if (!concept.name().equals(saved.name()))
      history.add(CurriculumChange.renamed(concept, saved, tenant.accountId(), now));
    if (!Objects.equals(concept.description(), saved.description()))
      history.add(CurriculumChange.descriptionChanged(saved, tenant.accountId(), now));
    if (newLesson != null)
      history.add(
          CurriculumChange.moved(concept, saved, oldLesson, newLesson, tenant.accountId(), now));
    if (!history.isEmpty()) changes.append(tenant, history);
    return ConceptView.from(saved);
  }

  @Override
  @Transactional
  public ConceptView archive(TenantContext tenant, UUID conceptId) {
    access.requireAuthor(tenant);
    access.activeSubjectOfConcept(tenant, conceptId);
    Concept concept = find(tenant, conceptId);
    Instant now = clock.instant();
    Concept saved = concepts.save(tenant, concept.archive(now));
    if (concept.status() != saved.status())
      changes.append(tenant, List.of(CurriculumChange.archived(saved, tenant.accountId(), now)));
    return ConceptView.from(saved);
  }

  @Override
  @Transactional
  public ConceptView restore(TenantContext tenant, UUID conceptId) {
    access.requireAuthor(tenant);
    access.activeSubjectOfConcept(tenant, conceptId);
    Concept concept = find(tenant, conceptId);
    Instant now = clock.instant();
    Concept saved = concepts.save(tenant, concept.restore(now));
    if (concept.status() != saved.status())
      changes.append(tenant, List.of(CurriculumChange.restored(saved, tenant.accountId(), now)));
    return ConceptView.from(saved);
  }

  @Override
  @Transactional
  public void delete(TenantContext tenant, UUID conceptId) {
    access.requireAuthor(tenant);
    access.activeSubjectOfConcept(tenant, conceptId);
    Concept concept = find(tenant, conceptId);
    Topic lesson = findTopic(tenant, concept.topicId());
    Instant now = clock.instant();
    concepts.delete(tenant, concept);
    changes.append(
        tenant, List.of(CurriculumChange.deleted(concept, lesson, tenant.accountId(), now)));
  }

  @Override
  @Transactional
  public List<ConceptView> reorder(ReorderConceptsCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    access.activeSubjectOfTopic(tenant, command.lessonId());
    Topic lesson = findTopic(tenant, command.lessonId());
    if (!lesson.isLesson())
      throw new InvalidCurriculumDataException(CurriculumErrorCode.INVALID_PARENT, "/topicId");
    List<Concept> siblings = concepts.findByLessonForUpdate(tenant, lesson.id());
    SiblingOrder.requireSameSiblings(
        command.conceptIds(), siblings.stream().map(Concept::id).toList(), "/conceptIds");
    Map<UUID, Concept> byId =
        siblings.stream().collect(Collectors.toMap(Concept::id, Function.identity()));
    Instant now = clock.instant();
    List<UUID> order = command.conceptIds();
    List<Concept> reordered =
        IntStream.range(0, order.size())
            .mapToObj(index -> byId.get(order.get(index)).withSortOrder(index, now))
            .toList();
    List<Concept> saved = concepts.saveAll(tenant, reordered);
    if (!order.equals(siblings.stream().map(Concept::id).toList()))
      changes.append(tenant, List.of(CurriculumChange.reordered(lesson, tenant.accountId(), now)));
    return saved.stream().map(ConceptView::from).toList();
  }

  private int nextSortOrder(TenantContext tenant, UUID lessonId) {
    return SiblingOrder.next(
        concepts.findByLesson(tenant, lessonId).stream().map(Concept::sortOrder).toList());
  }

  private Topic findTopic(TenantContext tenant, UUID topicId) {
    return topics.findById(tenant, topicId).orElseThrow(CurriculumNotFoundException::new);
  }

  private Concept find(TenantContext tenant, UUID conceptId) {
    return concepts.findForUpdate(tenant, conceptId).orElseThrow(CurriculumNotFoundException::new);
  }
}
