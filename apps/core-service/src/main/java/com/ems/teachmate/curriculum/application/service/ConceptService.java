package com.ems.teachmate.curriculum.application.service;

import com.ems.teachmate.curriculum.application.command.CreateConceptCommand;
import com.ems.teachmate.curriculum.application.command.ReorderConceptsCommand;
import com.ems.teachmate.curriculum.application.command.UpdateConceptCommand;
import com.ems.teachmate.curriculum.application.port.in.ConceptUseCase;
import com.ems.teachmate.curriculum.application.port.out.ConceptStore;
import com.ems.teachmate.curriculum.application.port.out.TopicStore;
import com.ems.teachmate.curriculum.application.query.ConceptView;
import com.ems.teachmate.curriculum.domain.exception.CurriculumNotFoundException;
import com.ems.teachmate.curriculum.domain.model.Concept;
import com.ems.teachmate.curriculum.domain.model.SiblingOrder;
import com.ems.teachmate.curriculum.domain.model.Topic;
import com.ems.teachmate.tenancy.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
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
  private final CurriculumAccess access;
  private final Clock clock;

  public ConceptService(
      ConceptStore concepts, TopicStore topics, CurriculumAccess access, Clock clock) {
    this.concepts = concepts;
    this.topics = topics;
    this.access = access;
    this.clock = clock;
  }

  @Override
  @Transactional
  public ConceptView create(CreateConceptCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    Topic lesson = findTopic(tenant, command.lessonId());
    access.activeSubject(tenant, lesson.subjectId());
    Concept concept =
        Concept.create(
            lesson,
            command.name(),
            command.description(),
            nextSortOrder(tenant, lesson.id()),
            tenant.accountId(),
            clock.instant());
    return ConceptView.from(concepts.create(tenant, concept));
  }

  @Override
  @Transactional
  public ConceptView update(UpdateConceptCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    Concept concept = find(tenant, command.conceptId());
    access.activeSubject(tenant, concept.subjectId());
    concept.requireActive();
    Instant now = clock.instant();
    Concept updated = concept;
    if (command.name() != null || command.description() != null)
      updated =
          concept.update(
              command.name() == null ? concept.name() : command.name(),
              command.description() == null ? concept.description() : command.description(),
              now);
    if (command.lessonId() != null && !command.lessonId().equals(concept.topicId()))
      updated =
          updated.moveTo(
              findTopic(tenant, command.lessonId()),
              nextSortOrder(tenant, command.lessonId()),
              now);
    return ConceptView.from(concepts.save(tenant, updated));
  }

  @Override
  @Transactional
  public ConceptView archive(TenantContext tenant, UUID conceptId) {
    access.requireAuthor(tenant);
    Concept concept = find(tenant, conceptId);
    access.activeSubject(tenant, concept.subjectId());
    return ConceptView.from(concepts.save(tenant, concept.archive(clock.instant())));
  }

  @Override
  @Transactional
  public ConceptView restore(TenantContext tenant, UUID conceptId) {
    access.requireAuthor(tenant);
    Concept concept = find(tenant, conceptId);
    access.activeSubject(tenant, concept.subjectId());
    return ConceptView.from(concepts.save(tenant, concept.restore(clock.instant())));
  }

  @Override
  @Transactional
  public void delete(TenantContext tenant, UUID conceptId) {
    access.requireAuthor(tenant);
    Concept concept = find(tenant, conceptId);
    access.activeSubject(tenant, concept.subjectId());
    concepts.delete(tenant, concept);
  }

  @Override
  @Transactional
  public List<ConceptView> reorder(ReorderConceptsCommand command) {
    TenantContext tenant = command.tenant();
    access.requireAuthor(tenant);
    Topic lesson = findTopic(tenant, command.lessonId());
    access.activeSubject(tenant, lesson.subjectId());
    List<Concept> siblings = concepts.findByLesson(tenant, lesson.id());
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
    return concepts.saveAll(tenant, reordered).stream().map(ConceptView::from).toList();
  }

  private int nextSortOrder(TenantContext tenant, UUID lessonId) {
    return SiblingOrder.next(
        concepts.findByLesson(tenant, lessonId).stream().map(Concept::sortOrder).toList());
  }

  private Topic findTopic(TenantContext tenant, UUID topicId) {
    return topics.findById(tenant, topicId).orElseThrow(CurriculumNotFoundException::new);
  }

  private Concept find(TenantContext tenant, UUID conceptId) {
    return concepts.findById(tenant, conceptId).orElseThrow(CurriculumNotFoundException::new);
  }
}
